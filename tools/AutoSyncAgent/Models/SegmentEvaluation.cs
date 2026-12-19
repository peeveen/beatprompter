namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// Aggregate phase-alignment report for one audio segment under a candidate BPM plan,
/// returned by <see cref="Tools.SyncTimelineEvaluator.EvaluateSegment"/>.
/// </summary>
/// <param name="OvershootSeconds">Seconds by which the final predicted beat extends past the end of the audio file (0 if none).</param>
/// <param name="LeftoverSeconds">Seconds of audio onsets remaining after the final predicted beat (0 if none).</param>
/// <param name="BpmChangeCount">Number of line-to-line BPM transitions exceeding 0.05 BPM (measures tempo smoothness).</param>
/// <param name="MedianPhaseErrMs">50th-percentile absolute beat-to-onset phase error across all beats in the segment (ms).</param>
/// <param name="P90PhaseErrMs">90th-percentile absolute phase error across all beats in the segment (ms).</param>
/// <param name="MaxPhaseErrMs">Worst single-beat absolute phase error across the segment (ms).</param>
/// <param name="WorstLines">Top-N lines sorted descending by median (then max) phase error.</param>
public sealed record SegmentEvaluation(
	int SegmentIndex,
	string AudioName,
	double? AudioDurationSeconds,
	double LastBeatEndSeconds,
	double LastOnsetSeconds,
	double OvershootSeconds,
	double LeftoverSeconds,
	int BpmChangeCount,
	double? MedianPhaseErrMs,
	double? P90PhaseErrMs,
	double? MaxPhaseErrMs,
	List<LineDriftSummary> WorstLines
);
