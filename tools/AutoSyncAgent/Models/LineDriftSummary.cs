namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// Per-line phase-error metrics returned inside <see cref="SegmentEvaluation.WorstLines"/> and <c>lineRange</c>.
/// </summary>
/// <param name="MedianPhaseErrMs">Median absolute distance (ms) from this line's predicted beats to nearest audio onsets.</param>
/// <param name="MaxPhaseErrMs">Worst single-beat absolute error (ms) on this line.</param>
/// <param name="SignedMeanOffsetMs">
/// Mean signed offset <c>(onsetTime - predictedBeatTime)</c> in milliseconds:
/// positive means audio arrives AFTER the predicted beat (BPM is too fast);
/// negative means audio arrives BEFORE the predicted beat (BPM is too slow).
/// </param>
public sealed record LineDriftSummary(
	int LineId,
	int? SourceLineNumber,
	string LyricPreview,
	bool InChorus,
	int BeatCount,
	double EffectiveBpm,
	double StartSeconds,
	double EndSeconds,
	double MedianPhaseErrMs,
	double MaxPhaseErrMs,
	double SignedMeanOffsetMs
);
