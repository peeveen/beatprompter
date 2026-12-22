package com.stevenfrew.beatprompter.comm.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.IntentCompat
import com.stevenfrew.beatprompter.Logger
import com.stevenfrew.beatprompter.comm.Message
import com.stevenfrew.beatprompter.comm.ReceiverTasks
import com.stevenfrew.beatprompter.comm.SenderTask

class DeviceReceiver<T>(
	private val senderTask: SenderTask<T>,
	private val receiverTasks: ReceiverTasks,
) : BroadcastReceiver() where T : Message {
	override fun onReceive(context: Context, intent: Intent) {
		if (intent.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
			// Something has disconnected.
			IntentCompat.getParcelableExtra(
				intent,
				BluetoothDevice.EXTRA_DEVICE,
				BluetoothDevice::class.java
			)?.apply {
				Logger.logComms({ "A Bluetooth device with address '$address' has disconnected." })
				val identifiers = buildSet {
					add(address)
					try {
						name?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
						if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
							alias?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
					} catch (se: SecurityException) {
						Logger.logComms(
							"A Bluetooth security exception was thrown while querying for a disconnected Bluetooth device name.",
							se
						)
					}
				}
				identifiers.forEach {
					receiverTasks.stopAndRemoveReceiversForDevice(it)
					senderTask.removeSendersForDevice(it)
				}
			}
		}
	}
}
