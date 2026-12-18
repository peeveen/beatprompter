namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// Human-readable warning emitted by the matcher when an audio/score mismatch or ambiguous section
/// cannot be fully resolved by BPM edits alone.
/// </summary>
/// <param name="LineNumber">1-based source line number in the BeatPrompter song file (or 0 for song-wide warnings).</param>
/// <param name="Message">Concise explanation shown in BeatPrompter's sync report.</param>
public sealed record AutoSyncWarning(int LineNumber, string Message);
