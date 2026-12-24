package com.stevenfrew.beatprompter.audio

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.stevenfrew.beatprompter.R
import java.io.File

/**
 * ExoPlayer implementation of AudioPlayer interface.
 */
@UnstableApi
class ExoPlayerAudioPlayer private constructor(
	context: Context,
	uri: Uri,
	private var currentVolume: Int,
	looping: Boolean
) : AudioPlayer {
	@OptIn(UnstableApi::class)
	private val internalPlayer: ExoPlayer = ExoPlayer.Builder(context).build().apply {
		setSeekParameters(SeekParameters.EXACT)
		setMediaItem(MediaItem.fromUri(uri))
		seekTo(0)
		volume = 0.01f * currentVolume
		repeatMode = if (looping) ExoPlayer.REPEAT_MODE_ALL else ExoPlayer.REPEAT_MODE_OFF
		addListener(object : Player.Listener {
			override fun onPlaybackStateChanged(state: Int) {
				if (state == Player.STATE_ENDED)
					playWhenReady = false
			}
		})
		prepare()
	}

	// Keep-alive player (inaudible 15 Hz stereo tone to prevent USB DAC auto-mute fade-in)
	constructor(context: Context) : this(
		context,
		Uri.Builder()
			.scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
			.authority(context.packageName)
			.path(R.raw.audio_keepalive.toString())
			.build(),
		100,
		true
	)

	constructor(context: Context, file: File, volume: Int) : this(
		context,
		Uri.fromFile(file),
		volume,
		false
	)

	override fun seekTo(ms: Long) = internalPlayer.seekTo(ms)
	override fun stop() = internalPlayer.stop()
	override fun start() = internalPlayer.play()
	override fun pause() = internalPlayer.pause()

	override fun release() = internalPlayer.release()

	override val isPlaying: Boolean
		get() = internalPlayer.isPlaying

	override val duration: Long
		get() = internalPlayer.duration

	override var volume: Int
		get() = currentVolume
		set(value) {
			currentVolume = value
			internalPlayer.volume = value * 0.01f
		}
}
