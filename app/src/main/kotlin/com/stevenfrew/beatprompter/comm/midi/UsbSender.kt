package com.stevenfrew.beatprompter.comm.midi

import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import com.stevenfrew.beatprompter.comm.CommunicationType
import com.stevenfrew.beatprompter.comm.Message
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import com.stevenfrew.beatprompter.comm.midi.message.UsbMidiMessage

class UsbSender(
	private val connection: UsbDeviceConnection,
	private val endpoint: UsbEndpoint,
	name: String,
	type: CommunicationType,
	override val deviceNames: Set<String> = setOf(name)
) : MidiSenderBase(name, type) {
	override fun close() = connection.close()

	override fun sendMessageData(bytes: ByteArray, length: Int) {
		connection.bulkTransfer(endpoint, bytes, length, 5000)
	}

	override fun convertMessage(message: MidiMessage): Message = UsbMidiMessage(message)
}
