package com.stevenfrew.beatprompter.comm.midi

import android.content.Context
import android.content.pm.PackageManager
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.os.Build
import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.comm.CommunicationType
import com.stevenfrew.beatprompter.comm.ReceiverTasks
import com.stevenfrew.beatprompter.comm.SenderTask
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage

object NativeMidiController {
	private var deviceListener: MidiNativeDeviceListener? = null

	fun initialize(
		context: Context,
		senderTask: SenderTask<MidiMessage>,
		receiverTasks: ReceiverTasks
	) {
		if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MIDI)) {
			val manager =
				context.getSystemService(Context.MIDI_SERVICE) as MidiManager
			deviceListener =
				MidiNativeDeviceListener(
					CommunicationType.Midi,
					manager,
					senderTask,
					receiverTasks
				) { deviceInfo, midiManager -> addNativeDevice(deviceInfo, midiManager) }
			manager.apply {
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
					registerDeviceCallback(
						MidiManager.TRANSPORT_MIDI_BYTE_STREAM,
						context.mainExecutor,
						deviceListener!!
					)
					getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).forEach {
						addNativeDevice(it, manager)
					}
				} else {
					@Suppress("DEPRECATION")
					registerDeviceCallback(deviceListener, null)
					@Suppress("DEPRECATION")
					devices?.forEach {
						addNativeDevice(it, manager)
					}
				}
			}
		}
	}

	private fun addNativeDevice(nativeDeviceInfo: MidiDeviceInfo, manager: MidiManager) {
		if (nativeDeviceInfo.type != MidiDeviceInfo.TYPE_BLUETOOTH &&
			BeatPrompter.preferences.midiConnectionTypes.contains(ConnectionType.Native)
		)
			manager.openDevice(nativeDeviceInfo, deviceListener, null)
	}
}
