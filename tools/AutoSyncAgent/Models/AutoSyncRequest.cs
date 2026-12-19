namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// Top-level JSON request piped from Kotlin's <c>ProcessAutoSyncMatcher</c> (or loaded from a dumped
/// <c>.sync-request.json</c> file) into this .NET tool.
/// </summary>
/// <param name="SchemaVersion">Protocol version integer (currently 1) for forward-compatible IPC evolution.</param>
/// <param name="Title">Song title (untrusted metadata).</param>
/// <param name="Artist">Song artist (untrusted metadata).</param>
/// <param name="Variation">Song variation name, e.g. "Guitaraoke" (untrusted metadata).</param>
/// <param name="Segments">Audio segments to synchronize.</param>
public sealed record AutoSyncRequest(
	int SchemaVersion,
	string Title,
	string Artist,
	string Variation,
	List<AutoSyncSegment> Segments
);
