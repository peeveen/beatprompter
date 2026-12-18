namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// Simulated playback start/end timestamps for one <see cref="AutoSyncLine"/> under a specific BPM map,
/// produced by <see cref="Tools.SyncTimelineEvaluator.ComputeLineTimings"/>.
/// </summary>
public sealed record LineTiming(
	AutoSyncLine Line,
	double EffectiveBpm,
	double StartSeconds,
	double EndSeconds
);
