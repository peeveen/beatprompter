package com.stevenfrew.beatprompter.comm.midi

import android.bluetooth.BluetoothDevice
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.os.Build
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.comm.CommunicationType
import com.stevenfrew.beatprompter.comm.ConnectionDescriptor
import com.stevenfrew.beatprompter.comm.ConnectionNotificationTask
import com.stevenfrew.beatprompter.comm.ReceiverTasks
import com.stevenfrew.beatprompter.comm.SenderTask
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import java.util.concurrent.ConcurrentHashMap

internal class MidiNativeDeviceListener(
	private val commType: CommunicationType,
	private val manager: MidiManager,
	private val senderTask: SenderTask<MidiMessage>,
	private val receiverTasks: ReceiverTasks,
	private val addDeviceFn: ((deviceInfo: MidiDeviceInfo, manager: MidiManager) -> Unit)?
) : MidiManager.OnDeviceOpenedListener, MidiManager.DeviceCallback() {
	private val openedDeviceKeys = ConcurrentHashMap<Int, String>()

	override fun onDeviceAdded(deviceInfo: MidiDeviceInfo) =
		addDeviceFn?.invoke(deviceInfo, manager) ?: Unit

	override fun onDeviceRemoved(deviceInfo: MidiDeviceInfo) {
		val namesToRemove = buildSet {
			openedDeviceKeys.remove(deviceInfo.id)?.let { add(it) }
			addAll(getDeviceNames(deviceInfo))
		}
		namesToRemove.forEach {
			senderTask.removeSendersForDevice(it)
			receiverTasks.stopAndRemoveReceiversForDevice(it)
		}
	}

	override fun onDeviceOpened(openedDevice: MidiDevice?) {
		try {
			openedDevice?.apply {
				getDisplayName(this.info)?.also { deviceName ->
					openedDeviceKeys[info.id] = deviceName
					info.ports.forEach {
						when (it.type) {
							MidiDeviceInfo.PortInfo.TYPE_OUTPUT -> senderTask.addSender(
								deviceName,
								NativeSender(
									openedDevice,
									openedDevice.openInputPort(it.portNumber),
									deviceName,
									commType
								)
							)

							MidiDeviceInfo.PortInfo.TYPE_INPUT -> receiverTasks.addReceiver(
								"$deviceName#${it.portNumber}",
								deviceName,
								NativeReceiver(
									openedDevice,
									openedDevice.openOutputPort(it.portNumber),
									deviceName,
									commType
								)
							)
						}
					}
					ConnectionNotificationTask.addConnection(
						ConnectionDescriptor(
							deviceName,
							commType
						)
					)
				}
			}
		} catch (_: Exception) {
			// Obviously not for us.
		}
	}

	companion object {
		private fun getBluetoothDevice(deviceInfo: MidiDeviceInfo): BluetoothDevice? =
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
				deviceInfo.properties.getParcelable(
					MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE,
					BluetoothDevice::class.java
				)
			else {
				@Suppress("DEPRECATION")
				deviceInfo.properties.getParcelable(MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE)
			}

		private fun getBluetoothDeviceName(device: BluetoothDevice): String? =
			try {
				device.name?.trim()?.takeIf { it.isNotEmpty() }
			} catch (se: SecurityException) {
				Logger.logComms(
					"A Bluetooth security exception was thrown while querying for a Bluetooth device name.",
					se
				)
				null
			}

		private fun getBluetoothDeviceAlias(device: BluetoothDevice): String? =
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
				try {
					device.alias?.trim()?.takeIf { it.isNotEmpty() }
				} catch (se: SecurityException) {
					Logger.logComms(
						"A Bluetooth security exception was thrown while querying for a Bluetooth device alias.",
						se
					)
					null
				}
			else
				null

		fun getDisplayName(deviceInfo: MidiDeviceInfo): String? {
			val btDevice = getBluetoothDevice(deviceInfo)
			val btName = btDevice?.let { getBluetoothDeviceAlias(it) ?: getBluetoothDeviceName(it) }
			return btName ?: deviceInfo.properties.getString(MidiDeviceInfo.PROPERTY_NAME)?.trim()
				?.takeIf { it.isNotEmpty() }
		}

		fun getDeviceNames(deviceInfo: MidiDeviceInfo): Set<String> = buildSet {
			getBluetoothDevice(deviceInfo)?.let { btDevice ->
				getBluetoothDeviceAlias(btDevice)?.let { add(it) }
				getBluetoothDeviceName(btDevice)?.let { add(it) }
			}
			deviceInfo.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
				?.trim()
				?.takeIf { it.isNotEmpty() }
				?.let { add(it) }
			deviceInfo.properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT)
				?.trim()
				?.takeIf { it.isNotEmpty() }
				?.let { add(it) }
		}
	}
}
