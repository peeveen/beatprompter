package com.stevenfrew.beatprompter.comm.midi

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.content.pm.PackageManager
import android.media.midi.MidiManager
import android.media.midi.MidiManager.OnDeviceOpenedListener
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.comm.CommunicationType
import com.stevenfrew.beatprompter.comm.ReceiverTasks
import com.stevenfrew.beatprompter.comm.SenderTask
import com.stevenfrew.beatprompter.comm.bluetooth.AdapterReceiver
import com.stevenfrew.beatprompter.comm.bluetooth.Bluetooth
import com.stevenfrew.beatprompter.comm.bluetooth.DeviceReceiver
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import java.util.concurrent.ConcurrentHashMap

object BluetoothMidiController {
	private val MIDI_SERVICE_UUID = ParcelUuid.fromString("03B80E5A-EDE8-4B33-A751-6CE34EC4C700")
	private const val SCAN_DURATION_MS = 5000L

	// Due to this nonsense:
	// https://developer.android.com/reference/android/content/SharedPreferences.html#registerOnSharedPreferenceChangeListener(android.content.SharedPreferences.OnSharedPreferenceChangeListener)
	// we have to keep a reference to the prefs listener, or it gets garbage collected.
	private var prefsListener: OnSharedPreferenceChangeListener? = null
	private val mainHandler = Handler(Looper.getMainLooper())
	private val trackedAddresses = ConcurrentHashMap.newKeySet<String>()
	private val scanLock = Any()
	private var activeScanner: BluetoothLeScanner? = null
	private var activeScanCallback: ScanCallback? = null
	private var stopScanRunnable: Runnable? = null

	fun initialize(
		context: Context,
		senderTask: SenderTask<MidiMessage>,
		receiverTasks: ReceiverTasks
	) {
		val appContext = context.applicationContext
		Bluetooth.getBluetoothAdapter(appContext)?.also { bluetoothAdapter ->
			if (appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)) {
				val manager =
					appContext.getSystemService(Context.MIDI_SERVICE) as MidiManager
				val listener = MidiNativeDeviceListener(
					CommunicationType.BluetoothMidi,
					manager,
					senderTask,
					receiverTasks,
					null
				)

				Logger.logComms("Bluetooth adapter found.")
				Logger.logComms("Starting BandBluetooth sender thread.")
				Logger.logComms("BandBluetooth sender thread started.")

				appContext.apply {
					registerReceiver(
						/**
						 * User could switch Bluetooth functionality on/off at any time.
						 * We need to keep an eye on that.
						 */
						object : AdapterReceiver() {
							override fun onBluetoothDisabled() =
								onBluetoothStopped(senderTask, receiverTasks)

							override fun onBluetoothEnabled(context: Context) =
								attemptBluetoothMidiConnections(appContext, bluetoothAdapter, manager, listener)
						},
						IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
					)
					registerReceiver(
						DeviceReceiver(senderTask, receiverTasks),
						IntentFilter(BluetoothDevice.ACTION_ACL_DISCONNECTED)
					)
					registerReceiver(
						object : BroadcastReceiver() {
							override fun onReceive(context: Context, intent: Intent) {
								val device = IntentCompat.getParcelableExtra(
									intent,
									BluetoothDevice.EXTRA_DEVICE,
									BluetoothDevice::class.java
								) ?: return
								when (intent.action) {
									BluetoothDevice.ACTION_ACL_CONNECTED ->
										if (BeatPrompter.preferences.midiConnectionTypes.contains(ConnectionType.Bluetooth) &&
											BeatPrompter.preferences.bluetoothMidiDevices.contains(device.address)
										) {
											Logger.logComms({ "Bluetooth MIDI device '${device.address}' connected ... opening." })
											attemptMidiConnection(manager, device, listener)
										}

									BluetoothDevice.ACTION_ACL_DISCONNECTED ->
										trackedAddresses.remove(device.address)
								}
							}
						},
						IntentFilter().apply {
							addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
							addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
						}
					)
				}
				val prefsListener = OnSharedPreferenceChangeListener { _, key ->
					val midiBluetoothKey =
						BeatPrompter.appResources.getString(R.string.pref_midiConnectionTypes_key)
					val bluetoothMidiDevicesKey =
						BeatPrompter.appResources.getString(R.string.pref_bluetoothMidiDevices_key)
					when (key) {
						bluetoothMidiDevicesKey, midiBluetoothKey -> {
							Logger.logComms("Bluetooth MIDI connection types or target devices changed ... restarting connections.")
							Logger.logComms("Removing all Bluetooth MIDI senders & receivers.")
							onBluetoothStopped(senderTask, receiverTasks)
							if (BeatPrompter.preferences.midiConnectionTypes.contains(ConnectionType.Bluetooth)) {
								Logger.logComms("Bluetooth is still a selected MIDI connection type ... attempting Bluetooth MIDI connections.")
								attemptBluetoothMidiConnections(appContext, bluetoothAdapter, manager, listener)
							}
						}
					}
				}
				BeatPrompter.preferences.registerOnSharedPreferenceChangeListener(prefsListener)
				this.prefsListener = prefsListener
				attemptBluetoothMidiConnections(appContext, bluetoothAdapter, manager, listener)
			}
		}
	}

	/**
	 * Called when Bluetooth is switched off.
	 */
	private fun onBluetoothStopped(
		senderTask: SenderTask<MidiMessage>,
		receiverTasks: ReceiverTasks
	) {
		Logger.logComms("Bluetooth has stopped.")
		stopActiveScan()
		trackedAddresses.clear()
		senderTask.removeAll(CommunicationType.BluetoothMidi)
		receiverTasks.stopAndRemoveAll(CommunicationType.BluetoothMidi)
	}

	private fun attemptBluetoothMidiConnections(
		context: Context,
		bluetoothAdapter: BluetoothAdapter,
		manager: MidiManager,
		listener: OnDeviceOpenedListener
	) {
		stopActiveScan()
		if (!BeatPrompter.preferences.midiConnectionTypes.contains(ConnectionType.Bluetooth))
			return
		if (!bluetoothAdapter.isEnabled)
			return
		val selectedAddresses = BeatPrompter.preferences.bluetoothMidiDevices
		val targetDevices = Bluetooth.getPairedDevices(bluetoothAdapter)
			.filter { selectedAddresses.contains(it.address) }
		if (targetDevices.isEmpty())
			return

		val connectedAddresses = getConnectedGattAddresses(context)
		val [alreadyConnected, remaining] = targetDevices.partition { connectedAddresses.contains(it.address) }
		alreadyConnected.forEach { attemptMidiConnection(manager, it, listener) }
		if (remaining.isEmpty())
			return

		if (!startBleAvailabilityScan(context, bluetoothAdapter, remaining, manager, listener))
			remaining.forEach { attemptMidiConnection(manager, it, listener) }
	}

	@SuppressLint("MissingPermission")
	private fun getConnectedGattAddresses(context: Context): Set<String> {
		if ((Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) &&
			(ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
		)
			return emptySet()
		val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
			?: return emptySet()
		return try {
			buildSet {
				bluetoothManager.getConnectedDevices(BluetoothProfile.GATT).forEach { add(it.address) }
				bluetoothManager.getConnectedDevices(BluetoothProfile.GATT_SERVER).forEach { add(it.address) }
			}
		} catch (se: SecurityException) {
			Logger.logComms("SecurityException querying connected GATT devices.", se)
			emptySet()
		}
	}

	private fun canScanBle(context: Context): Boolean =
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
			ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
		else
			ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

	@SuppressLint("MissingPermission")
	private fun startBleAvailabilityScan(
		context: Context,
		bluetoothAdapter: BluetoothAdapter,
		targetDevices: List<BluetoothDevice>,
		manager: MidiManager,
		listener: OnDeviceOpenedListener
	): Boolean {
		if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) || !canScanBle(context))
			return false
		val scanner = bluetoothAdapter.bluetoothLeScanner ?: return false
		val pendingByAddress = ConcurrentHashMap(targetDevices.associateBy { it.address })

		fun handleResult(result: ScanResult) {
			val matched = pendingByAddress.remove(result.device.address) ?: return
			Logger.logComms({ "BLE MIDI device '${matched.address}' detected via scan ... opening." })
			attemptMidiConnection(manager, matched, listener)
			if (pendingByAddress.isEmpty())
				stopActiveScan()
		}

		val callback = object : ScanCallback() {
			override fun onScanResult(callbackType: Int, result: ScanResult) = handleResult(result)

			override fun onBatchScanResults(results: MutableList<ScanResult>) =
				results.forEach { handleResult(it) }

			override fun onScanFailed(errorCode: Int) {
				Logger.logComms({ "BLE MIDI availability scan failed with error code $errorCode." })
				stopActiveScan()
			}
		}

		val filters = targetDevices.map {
			ScanFilter.Builder().setDeviceAddress(it.address).build()
		} + ScanFilter.Builder().setServiceUuid(MIDI_SERVICE_UUID).build()
		val settings = ScanSettings.Builder()
			.setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
			.build()

		synchronized(scanLock) {
			activeScanner = scanner
			activeScanCallback = callback
			val timeoutRunnable = Runnable {
				Logger.logComms("BLE MIDI availability scan timed out.")
				stopActiveScan()
			}
			stopScanRunnable = timeoutRunnable
			return try {
				scanner.startScan(filters, settings, callback)
				mainHandler.postDelayed(timeoutRunnable, SCAN_DURATION_MS)
				true
			} catch (e: Exception) {
				Logger.logComms("Failed to start BLE MIDI availability scan.", e)
				activeScanner = null
				activeScanCallback = null
				stopScanRunnable = null
				false
			}
		}
	}

	@SuppressLint("MissingPermission")
	private fun stopActiveScan() =
		synchronized(scanLock) {
			stopScanRunnable?.let { mainHandler.removeCallbacks(it) }
			stopScanRunnable = null
			val scanner = activeScanner
			val callback = activeScanCallback
			activeScanner = null
			activeScanCallback = null
			if (scanner != null && callback != null)
				try {
					scanner.stopScan(callback)
				} catch (_: Exception) {
					// Adapter may already be off or permission revoked.
				}
		}

	private fun attemptMidiConnection(
		manager: MidiManager,
		device: BluetoothDevice,
		listener: OnDeviceOpenedListener
	) {
		if (!trackedAddresses.add(device.address))
			return
		try {
			manager.openBluetoothDevice(
				device,
				{ openedDevice ->
					if (openedDevice == null)
						trackedAddresses.remove(device.address)
					else
						listener.onDeviceOpened(openedDevice)
				},
				null
			)
		} catch (_: Exception) {
			trackedAddresses.remove(device.address)
		}
	}
}
