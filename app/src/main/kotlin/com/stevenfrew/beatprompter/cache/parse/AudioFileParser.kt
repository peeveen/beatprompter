package com.stevenfrew.beatprompter.cache.parse

import android.media.MediaMetadataRetriever
import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.audio.tempo.WavPcmDecoder
import com.stevenfrew.beatprompter.cache.AudioFile
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.util.Utils
import org.w3c.dom.Element

/**
 * "Parses" audio files. Basically validates that the file IS ACTUALLY an audio file.
 */
class AudioFileParser(private val cachedCloudFile: CachedFile) : ContentParser<AudioFile> {
	override fun parse(element: Element?): AudioFile =
		try {
			// Try to read the length of the track. If it fails, it's not an audio file.
			AudioFile.readAudioFileLengthFromAttribute(element)?.let {
				AudioFile(cachedCloudFile, it)
			} ?: WavPcmDecoder.readDurationNanos(cachedCloudFile.file)?.let {
				AudioFile(cachedCloudFile, it)
			} ?: run {
				val retriever = MediaMetadataRetriever()
				try {
					retriever.setDataSource(cachedCloudFile.file.absolutePath)
					retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.let {
						AudioFile(cachedCloudFile, Utils.milliToNano(it.toLong()))
					}
				} finally {
					try {
						retriever.release()
					} catch (_: Exception) {
					}
				}
			}
		} catch (_: Exception) {
			// Not bothered about what the exception is ... file is obviously shite.
			null
		} ?: throw InvalidBeatPrompterFileException(R.string.notAnAudioFile, cachedCloudFile.name)
}
