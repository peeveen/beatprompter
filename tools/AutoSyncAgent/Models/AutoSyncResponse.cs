namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// Top-level JSON response printed to stdout and read back by Kotlin's <c>ProcessAutoSyncMatcher</c>.
/// </summary>
/// <param name="BpmByLineId">Final chosen BPM value for each synced line ID.</param>
/// <param name="SyncedSegmentIndices">Indices of segments that had audio onsets and were synchronized.</param>
/// <param name="Warnings">Optional diagnostic warnings surfaced in the corpus report or UI.</param>
public sealed record AutoSyncResponse(
	Dictionary<int, double> BpmByLineId,
	HashSet<int> SyncedSegmentIndices,
	List<AutoSyncWarning> Warnings
);
