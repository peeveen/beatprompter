namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// One contiguous audio segment within a song (most songs have a single segment 0; medleys can have more).
/// Mirrored from Kotlin's <c>AutoSyncProcessSegment</c>.
/// </summary>
/// <param name="SegmentIndex">Zero-based index identifying this segment in tool calls and responses.</param>
/// <param name="AudioFilePath">Local path to the source audio file on disk (used by <see cref="Audio.WavWindowReader"/> for raw WAV inspection).</param>
/// <param name="AudioName">Display filename of the audio track (untrusted metadata).</param>
/// <param name="AudioDurationSeconds">Total audio duration in seconds, if known.</param>
/// <param name="Onsets">Pre-detected whole-song spectral-flux onsets computed by BeatPrompter's DSP detector, sorted ascending by time.</param>
/// <param name="BaselineBpmByLineId">BeatPrompter's built-in DSP matcher's suggested BPM per line ID (the agent's starting benchmark).</param>
/// <param name="Lines">Ordered list of beat-bearing song lines belonging to this audio segment.</param>
public sealed record AutoSyncSegment(
	int SegmentIndex,
	string AudioFilePath,
	string AudioName,
	double? AudioDurationSeconds,
	List<AutoSyncOnset> Onsets,
	Dictionary<int, double> BaselineBpmByLineId,
	List<AutoSyncLine> Lines
);
