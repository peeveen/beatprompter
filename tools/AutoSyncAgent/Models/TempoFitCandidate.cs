namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// One candidate tempo peak discovered by <see cref="Tools.SyncTimelineEvaluator.FitTempoOnOnsets"/>.
/// </summary>
/// <param name="Bpm">Refined tempo estimate (0.05 BPM search resolution, rounded to 2 decimals).</param>
/// <param name="Confidence">Harmonic circular phase-coherence score in [0..1] (higher = tighter rhythmic lock).</param>
/// <param name="AnchorSeconds">First predicted beat timestamp in the analyzed window implied by the circular mean phase.</param>
/// <param name="MatchedOnsets">Number of window onsets falling within +/-45ms of the candidate beat grid.</param>
/// <param name="TotalWindowOnsets">Total number of onsets present in the analyzed window.</param>
public sealed record TempoFitCandidate(
	double Bpm,
	double Confidence,
	double AnchorSeconds,
	int MatchedOnsets,
	int TotalWindowOnsets
);
