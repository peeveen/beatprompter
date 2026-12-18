namespace BeatPrompter.AutoSyncAgent.Audio;

/// <summary>
/// Decoded mono audio slice returned by <see cref="WavWindowReader.ReadMonoWindow"/>.
/// </summary>
/// <param name="SampleRate">Audio sample rate in Hz (typically 44100 or 48000).</param>
/// <param name="StartSeconds">Exact frame-aligned start timestamp of <paramref name="Samples"/>[0] within the file.</param>
/// <param name="DurationSeconds">Actual decoded duration of <paramref name="Samples"/> in seconds.</param>
/// <param name="TotalFileDurationSeconds">Full duration of the source WAV file in seconds.</param>
/// <param name="Samples">Mono audio samples normalized to [-1.0, 1.0].</param>
public sealed record WavWindowSamples(
	int SampleRate,
	double StartSeconds,
	double DurationSeconds,
	double TotalFileDurationSeconds,
	float[] Samples
);
