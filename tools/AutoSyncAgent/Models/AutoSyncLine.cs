namespace BeatPrompter.AutoSyncAgent.Models;

/// <summary>
/// One beat-bearing line from a BeatPrompter song file, mirrored from Kotlin's <c>AutoSyncProcessLine</c>.
/// </summary>
/// <param name="Id">Unique per-request line identifier used as the key in <c>bpmByLineId</c> maps.</param>
/// <param name="SourceLineNumber">1-based line number in the original BeatPrompter <c>.txt</c> file (for user warnings).</param>
/// <param name="LyricText">Raw lyric text (untrusted metadata; always fenced inside <c>&lt;untrusted_song_text&gt;</c>).</param>
/// <param name="Chords">Chords appearing on this line (helpful musical cues for section boundaries).</param>
/// <param name="Comments">Song-file comments attached to this line (e.g. "Intro", "Guitar Solo").</param>
/// <param name="InChorus">True when the line belongs to a chorus section.</param>
/// <param name="BeatCount">Number of beats displayed/evaluated on this line (determines line end time).</param>
/// <param name="ClockAdvanceBeats">Beats added to the cumulative song clock before the next line (usually equals <paramref name="BeatCount"/>).</param>
/// <param name="Bpb">Beats per bar (time signature numerator, e.g. 4 for 4/4).</param>
/// <param name="AuthoredBpm">BPM originally written in the song file before auto-sync.</param>
/// <param name="HasInlineBpmTag">True if the original song file explicitly placed an inline BPM directive on this line.</param>
/// <param name="PrecedingFixedNanos">Non-BPM fixed time (e.g. pause directives) inserted before this line starts, in nanoseconds.</param>
public sealed record AutoSyncLine(
	int Id,
	int? SourceLineNumber,
	string LyricText,
	List<string> Chords,
	List<string> Comments,
	bool InChorus,
	int BeatCount,
	int ClockAdvanceBeats,
	int Bpb,
	double AuthoredBpm,
	bool HasInlineBpmTag,
	long PrecedingFixedNanos
)
{
	/// <summary>Convenience conversion of <see cref="PrecedingFixedNanos"/> to seconds.</summary>
	public double PrecedingFixedSeconds => PrecedingFixedNanos / 1_000_000_000.0;
}
