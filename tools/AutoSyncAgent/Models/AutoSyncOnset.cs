namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// A single detected musical note/drum attack (onset) in an audio track.
/// </summary>
/// <param name="TimeSeconds">Timestamp of the onset in seconds from the start of the audio segment.</param>
/// <param name="Strength">Normalized onset strength in (0..1], relative to the peak flux of the analyzed scope.</param>
public sealed record AutoSyncOnset(double TimeSeconds, double Strength);
