package com.stevenfrew.beatprompter

import android.bluetooth.BluetoothDevice
import android.hardware.usb.UsbDevice
import android.media.midi.MidiDeviceInfo
import android.os.Bundle
import android.util.Log
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.comm.CommunicationType
import com.stevenfrew.beatprompter.comm.MessageQueue
import com.stevenfrew.beatprompter.comm.MessageType
import com.stevenfrew.beatprompter.comm.Receiver
import com.stevenfrew.beatprompter.comm.ReceiverTask
import com.stevenfrew.beatprompter.comm.ReceiverTasks
import com.stevenfrew.beatprompter.comm.Sender
import com.stevenfrew.beatprompter.comm.SenderTask
import com.stevenfrew.beatprompter.comm.midi.MidiNativeDeviceListener
import com.stevenfrew.beatprompter.comm.midi.UsbBroadcastReceiver
import com.stevenfrew.beatprompter.comm.midi.message.MidiMessage
import com.stevenfrew.beatprompter.song.line.TextLine
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TestMidiDeviceSections {
	init {
		TestUtils.init()
	}

	private fun parseTextLines(
		songText: String,
		variation: String? = null,
		connectedMidiDevices: Set<String> = emptySet()
	): Pair<List<String>, List<ContentParsingError>> {
		val tempFile = File.createTempFile("test_midi_device_section", ".txt").apply {
			deleteOnExit()
			writeText(songText.trimIndent())
		}
		val parseResult = TestUtils.parseSong(
			tempFile,
			variation = variation,
			connectedMidiDevices = connectedMidiDevices
		)
		val lines = parseResult.first.lines.filterIsInstance<TextLine>().map { it.text }
		return lines to parseResult.second
	}

	@Test
	fun testMidiDeviceInclusionWhenConnectedAndDisconnected() {
		val songText = """
			{title: MIDI Device Inclusion Test}
			Always Included
			{with_midi_device: WIDI Master}
			Only When WIDI Connected
			{end_with_midi_device}
			After Section
		"""

		val (connectedLines, connectedErrors) = parseTextLines(
			songText,
			connectedMidiDevices = setOf("WIDI Master")
		)
		assertTrue(connectedErrors.isEmpty())
		assertEquals(
			listOf("Always Included", "Only When WIDI Connected", "After Section"),
			connectedLines
		)

		val (disconnectedLines, disconnectedErrors) = parseTextLines(
			songText,
			connectedMidiDevices = emptySet()
		)
		assertTrue(disconnectedErrors.isEmpty())
		assertEquals(
			listOf("Always Included", "After Section"),
			disconnectedLines
		)
	}

	@Test
	fun testMidiDeviceExclusionWhenConnectedAndDisconnected() {
		val songText = """
			{title: MIDI Device Exclusion Test}
			Always Included
			{without_midi_device: WIDI Master}
			Excluded When WIDI Connected
			{end_without_midi_device}
			After Section
		"""

		val (connectedLines, connectedErrors) = parseTextLines(
			songText,
			connectedMidiDevices = setOf("WIDI Master")
		)
		assertTrue(connectedErrors.isEmpty())
		assertEquals(
			listOf("Always Included", "After Section"),
			connectedLines
		)

		val (disconnectedLines, disconnectedErrors) = parseTextLines(
			songText,
			connectedMidiDevices = emptySet()
		)
		assertTrue(disconnectedErrors.isEmpty())
		assertEquals(
			listOf("Always Included", "Excluded When WIDI Connected", "After Section"),
			disconnectedLines
		)
	}

	@Test
	fun testAllTagSynonyms() {
		val songText = """
			{title: MIDI Device Synonyms Test}
			{with_midi_device: Pedal}
			Inc1
			{end_with_midi_device}
			{withmididevice: Pedal}
			Inc2
			{endwithmididevice}
			{without_midi_device: Other}
			Exc1
			{end_without_midi_device}
			{withoutmididevice: Other}
			Exc2
			{endwithoutmididevice}
		"""

		val (lines, errors) = parseTextLines(
			songText,
			connectedMidiDevices = setOf("Pedal")
		)
		assertTrue(errors.isEmpty())
		assertEquals(
			listOf("Inc1", "Inc2", "Exc1", "Exc2"),
			lines
		)
	}

	@Test
	fun testMultipleCommaSeparatedDevicesAndCaseInsensitivity() {
		val songText = """
			{title: Multiple MIDI Devices Test}
			{with_midi_device: Helix, WIDI Master}
			Included For Either Device
			{end_with_midi_device}
			{without_midi_device: Kemper, widi master}
			Excluded For Kemper Or WIDI
			{end_without_midi_device}
			Common Line
		"""

		val (linesWithWidi, errorsWithWidi) = parseTextLines(
			songText,
			connectedMidiDevices = setOf("WIDI MASTER")
		)
		assertTrue(errorsWithWidi.isEmpty())
		assertEquals(
			listOf("Included For Either Device", "Common Line"),
			linesWithWidi
		)

		val (linesWithHelix, errorsWithHelix) = parseTextLines(
			songText,
			connectedMidiDevices = setOf("helix")
		)
		assertTrue(errorsWithHelix.isEmpty())
		assertEquals(
			listOf("Included For Either Device", "Excluded For Kemper Or WIDI", "Common Line"),
			linesWithHelix
		)
	}

	@Test
	fun testDeviceAliasMatching() {
		val songText = """
			{title: Alias Matching Test}
			{with_midi_device: My Pedalboard}
			Included By Alias
			{end_with_midi_device}
			{with_midi_device: WIDI Master}
			Included By Name
			{end_with_midi_device}
			{without_midi_device: My Pedalboard}
			Excluded By Alias
			{end_without_midi_device}
			Always Here
		"""

		// Connected MIDI device reports both its hardware name and user-defined Bluetooth alias
		val [lines, errors] = parseTextLines(
			songText,
			connectedMidiDevices = setOf("WIDI Master", "My Pedalboard")
		)
		assertTrue(errors.isEmpty())
		assertEquals(
			listOf(
				"Included By Alias",
				"Included By Name",
				"Always Here"
			),
			lines
		)
	}

	@Test
	fun testNestedWithVariationsAndCombinedInclusionExclusion() {
		val songText = """
			{title: Nested MIDI Device And Variation Test}
			{variations: Band, Acoustic}
			{varstart: Band}
			{with_midi_device: Synth}
			{without_midi_device: BackupSynth}
			Band With Primary Synth Only
			{end_without_midi_device}
			Band With Any Synth
			{end_with_midi_device}
			{varend}
			Always Shown
		"""

		val [bandSynthOnly, err1] = parseTextLines(
			songText,
			variation = "Band",
			connectedMidiDevices = setOf("Synth")
		)
		assertTrue(err1.isEmpty())
		assertEquals(
			listOf("Band With Primary Synth Only", "Band With Any Synth", "Always Shown"),
			bandSynthOnly
		)

		val [bandBothSynths, err2] = parseTextLines(
			songText,
			variation = "Band",
			connectedMidiDevices = setOf("Synth", "BackupSynth")
		)
		assertTrue(err2.isEmpty())
		assertEquals(
			listOf("Band With Any Synth", "Always Shown"),
			bandBothSynths
		)

		val [acousticWithSynth, err3] = parseTextLines(
			songText,
			variation = "Acoustic",
			connectedMidiDevices = setOf("Synth")
		)
		assertTrue(err3.isEmpty())
		assertEquals(
			listOf("Always Shown"),
			acousticWithSynth
		)
	}

	@Test
	fun testVariablesInsideExcludedMidiDeviceSectionAreNotApplied() {
		val songText = """
			{title: Conditional Variable Test}
			{var: rig, DefaultRig}
			{with_midi_device: Helix}
			{var: rig, HelixRig}
			{end_with_midi_device}
			Using [[rig]]
		"""

		val [linesDisconnected, errDisconnected] = parseTextLines(
			songText,
			connectedMidiDevices = emptySet()
		)
		assertTrue(errDisconnected.isEmpty())
		assertEquals(listOf("Using DefaultRig"), linesDisconnected)

		val [linesConnected, errConnected] = parseTextLines(
			songText,
			connectedMidiDevices = setOf("Helix")
		)
		assertTrue(errConnected.isEmpty())
		assertEquals(listOf("Using HelixRig"), linesConnected)
	}

	@Test
	fun testMismatchedEndTagReportsErrorWithoutCrashing() {
		val songText = """
			{title: Mismatched End Tag Test}
			Line Before
			{end_with_midi_device}
			Line After
		"""

		val [lines, errors] = parseTextLines(songText)
		assertTrue(errors.isNotEmpty())
		assertEquals(listOf("Line Before", "Line After"), lines)
	}

	@Test
	fun testMidiNativeDeviceListenerCollectsNameProductAndBluetoothNames() {
		val btDevice = mockk<BluetoothDevice> {
			every { name } returns "WIDI Master"
			every { alias } returns "Stage Pedalboard"
		}
		val props = mockk<Bundle> {
			every { getString(MidiDeviceInfo.PROPERTY_NAME) } returns "CME WIDI Master"
			every { getString(MidiDeviceInfo.PROPERTY_PRODUCT) } returns "WIDI Master"
			@Suppress("DEPRECATION")
			every { getParcelable<BluetoothDevice>(MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE) } returns btDevice
			every {
				getParcelable(MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE, BluetoothDevice::class.java)
			} returns btDevice
		}
		val deviceInfo = mockk<MidiDeviceInfo> {
			every { properties } returns props
		}

		val names = MidiNativeDeviceListener.getDeviceNames(deviceInfo)
		assertTrue(names.contains("WIDI Master"))
		assertTrue(names.contains("CME WIDI Master"))
	}

	@Test
	fun testSenderTaskAndReceiverTasksConnectedDeviceNamesAndRemoval() {
		mockkStatic(Log::class)
		every { Log.d(any(), any()) } returns 0
		every { Log.e(any(), any(), any()) } returns 0
		try {
			val senderTask = SenderTask(MessageQueue<MidiMessage>(16))
			val sender = object : Sender<MidiMessage> {
				override val name = "Stage Pedalboard"
				override val type = CommunicationType.BluetoothMidi
				override val messageType = MessageType.Midi
				override val deviceNames = setOf("Stage Pedalboard", "WIDI Master")
				override fun send(messages: List<MidiMessage>) {}
				override fun close() {}
			}

			senderTask.addSender("Stage Pedalboard", sender)
			assertEquals(setOf("Stage Pedalboard", "WIDI Master"), senderTask.connectedDeviceNames)

			// Removing by original hardware name removes the sender even though its display name is the alias
			senderTask.removeSendersForDevice("WIDI Master")
			assertTrue(senderTask.connectedDeviceNames.isEmpty())
			assertEquals(0, senderTask.senderCount)

			val receiverTasks = ReceiverTasks()
			val receiver = object : Receiver {
				@Volatile
				var closed = false
				override val name = "Stage Pedalboard"
				override val type = CommunicationType.BluetoothMidi
				override val deviceNames = setOf("Stage Pedalboard", "WIDI Master")
				override fun receive() {
					while (!closed) {
						Thread.sleep(10)
					}
				}
				override fun unregister(task: ReceiverTask) {}
				override fun close() {
					closed = true
				}
			}

			receiverTasks.addReceiver("Stage Pedalboard", "Stage Pedalboard", receiver)
			assertEquals(setOf("Stage Pedalboard", "WIDI Master"), receiverTasks.connectedDeviceNames)
			assertFalse(receiver.closed)

			receiverTasks.stopAndRemoveReceiversForDevice("WIDI Master")
			assertTrue(receiver.closed)
			assertTrue(receiverTasks.connectedDeviceNames.isEmpty())
			assertEquals(0, receiverTasks.taskCount)
		} finally {
			unmockkStatic(Log::class)
		}
	}

	@Test
	fun testMidiDeviceNamesAreTrimmedAcrossSourcesAndMatching() {
		val props = mockk<Bundle> {
			every { getString(MidiDeviceInfo.PROPERTY_NAME) } returns "  LINE 6 HELIX    "
			every { getString(MidiDeviceInfo.PROPERTY_PRODUCT) } returns "HELIX   "
			@Suppress("DEPRECATION")
			every { getParcelable<BluetoothDevice>(MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE) } returns null
			every {
				getParcelable(MidiDeviceInfo.PROPERTY_BLUETOOTH_DEVICE, BluetoothDevice::class.java)
			} returns null
		}
		val deviceInfo = mockk<MidiDeviceInfo> {
			every { properties } returns props
		}

		assertEquals("LINE 6 HELIX", MidiNativeDeviceListener.getDisplayName(deviceInfo))
		assertEquals(setOf("LINE 6 HELIX", "HELIX"), MidiNativeDeviceListener.getDeviceNames(deviceInfo))

		val usbDevice = mockk<UsbDevice> {
			every { deviceName } returns " /dev/bus/usb/001/002 "
			every { manufacturerName } returns " LINE 6  "
			every { productName } returns " HELIX    "
		}
		assertEquals(
			setOf("/dev/bus/usb/001/002", "HELIX", "LINE 6 HELIX"),
			UsbBroadcastReceiver.getDeviceNames(usbDevice)
		)

		val songText = """
			{title: Trailing Whitespace Test}
			{with_midi_device: LINE 6 HELIX}
			Helix active
			{end_with_midi_device}
		"""
		val [lines, errors] = parseTextLines(
			songText,
			connectedMidiDevices = setOf("LINE 6 HELIX    ")
		)
		assertTrue(errors.isEmpty())
		assertEquals(listOf("Helix active"), lines)
	}
}
