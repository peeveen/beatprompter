using System.Text.Json.Nodes;
using BeatPrompter.AutoSyncAgent.Models;

namespace BeatPrompter.AutoSyncAgent.Tools;

/// <summary>
/// Deterministic timeline simulator and onset-alignment evaluator that mirrors BeatPrompter's
/// Kotlin <c>SyncAudioSegment</c> math to the exact nanosecond.
///
/// Why this exists in the agent architecture:
///   LLMs are weak at mental arithmetic over 70+ cumulative tempo lines. Giving Claude an exact,
///   fast C# simulator (<c>evaluate_bpm_plan</c>) and harmonic tempo searcher (<c>fit_local_tempo</c>)
///   offloads all math to deterministic code so Claude can focus on musical diagnosis and decision making.
/// </summary>
public static class SyncTimelineEvaluator
{
	// Ignore sub-0.05 BPM differences when counting tempo-change edits (matches Kotlin reporting threshold).
	private const double BpmChangeThreshold = 0.05;

	// An onset within +/-45ms of a predicted beat grid point counts as a "matched" onset in FitTempoOnOnsets.
	private const double MatchToleranceSeconds = 0.045;

	/// <summary>
	/// Exact match for Kotlin's integer-truncated <c>(60_000_000_000.0 / bpm).toLong()</c>.
	/// Using identical integer truncation avoids multi-millisecond cumulative drift between C# simulation
	/// and BeatPrompter's real playback clock over a 4-minute song.
	/// </summary>
	public static long NanosecondsPerBeat(double bpm) => (long)(60_000_000_000.0 / bpm);

	/// <summary>
	/// Walks every beat-bearing line in a segment cumulatively to compute its start and end timestamps.
	/// Key BeatPrompter nuance:
	///   - <see cref="AutoSyncLine.PrecedingFixedNanos"/> adds fixed non-BPM time (e.g. pause directives) BEFORE the line.
	///   - <see cref="AutoSyncLine.BeatCount"/> determines the line's visual/musical end time (<c>EndSeconds</c>).
	///   - <see cref="AutoSyncLine.ClockAdvanceBeats"/> determines how far the cumulative song clock advances
	///     to the NEXT line (usually equal to <c>BeatCount</c>, but can differ for overlapping/pickup lines).
	/// </summary>
	public static List<LineTiming> ComputeLineTimings(
		AutoSyncSegment segment,
		IReadOnlyDictionary<int, double> bpmByLineId
	)
	{
		var timings = new List<LineTiming>(segment.Lines.Count);
		long elapsedNanos = 0L;
		foreach (var line in segment.Lines)
		{
			elapsedNanos += line.PrecedingFixedNanos;
			double bpm = bpmByLineId.TryGetValue(line.Id, out double v) && v > 0.0 ? v : line.AuthoredBpm;
			double startSec = elapsedNanos / 1_000_000_000.0;
			long nsPerBeat = NanosecondsPerBeat(bpm);
			double endSec = (elapsedNanos + line.BeatCount * nsPerBeat) / 1_000_000_000.0;
			timings.Add(new LineTiming(line, bpm, startSec, endSec));
			elapsedNanos += line.ClockAdvanceBeats * nsPerBeat;
		}
		return timings;
	}

	/// <summary>
	/// Evaluates a candidate BPM plan against either the segment's default onsets or a blended
	/// onset list (when <c>sensitiveWavWindow</c> supplies sensitive WAV onsets for a quiet passage).
	/// Computes overall median/p90/max absolute phase error, overshoot/leftover, edit count,
	/// and per-line signed mean offset so Claude knows both magnitude and direction of drift.
	/// </summary>
	public static SegmentEvaluation EvaluateSegment(
		AutoSyncSegment segment,
		IReadOnlyDictionary<int, double> bpmByLineId,
		int worstCount = 12,
		List<AutoSyncOnset>? overrideOnsets = null
	)
	{
		var timings = ComputeLineTimings(segment, bpmByLineId);
		var onsets = overrideOnsets ?? segment.Onsets;
		double duration = segment.AudioDurationSeconds ?? (onsets.Count > 0 ? onsets[^1].TimeSeconds : 0.0);
		double lastOnset = onsets.Count > 0 ? onsets[^1].TimeSeconds : 0.0;
		double lastBeatEnd = timings.Count > 0 ? timings[^1].EndSeconds : 0.0;

		var allAbsErrorsMs = new List<double>();
		var lineSummaries = new List<LineDriftSummary>(timings.Count);
		int bpmChanges = 0;
		double? prevBpm = null;

		foreach (var timing in timings)
		{
			if (prevBpm.HasValue && Math.Abs(timing.EffectiveBpm - prevBpm.Value) > BpmChangeThreshold)
				bpmChanges++;
			prevBpm = timing.EffectiveBpm;

			if (onsets.Count == 0 || timing.Line.BeatCount <= 0)
				continue;

			long startNanos = (long)Math.Round(timing.StartSeconds * 1_000_000_000.0);
			long nsPerBeat = NanosecondsPerBeat(timing.EffectiveBpm);
			var lineAbsMs = new List<double>(timing.Line.BeatCount);
			double signedSumMs = 0.0;

			// Measure distance from every predicted beat in the line to the nearest detected audio onset.
			for (int k = 0; k < timing.Line.BeatCount; k++)
			{
				double beatSec = (startNanos + k * nsPerBeat) / 1_000_000_000.0;
				if (beatSec < 0.0 || (duration > 0.0 && beatSec > duration))
					continue;
				// Sign convention: onsetTime - beatTime
				//   > 0 => audio happened AFTER predicted beat  => predicted BPM is TOO FAST
				//   < 0 => audio happened BEFORE predicted beat => predicted BPM is TOO SLOW
				double signedSec = NearestOnsetSignedDeltaSeconds(onsets, beatSec);
				double absMs = Math.Abs(signedSec) * 1000.0;
				lineAbsMs.Add(absMs);
				allAbsErrorsMs.Add(absMs);
				signedSumMs += signedSec * 1000.0;
			}

			if (lineAbsMs.Count == 0)
				continue;

			lineAbsMs.Sort();
			double lineMed = lineAbsMs[lineAbsMs.Count / 2];
			double lineMax = lineAbsMs[^1];
			double signedMean = signedSumMs / lineAbsMs.Count;
			lineSummaries.Add(new LineDriftSummary(
				timing.Line.Id,
				timing.Line.SourceLineNumber,
				PreviewLyric(timing.Line.LyricText),
				timing.Line.InChorus,
				timing.Line.BeatCount,
				Math.Round(timing.EffectiveBpm, 2),
				Math.Round(timing.StartSeconds, 3),
				Math.Round(timing.EndSeconds, 3),
				Math.Round(lineMed, 1),
				Math.Round(lineMax, 1),
				Math.Round(signedMean, 1)
			));
		}

		double? medianErr = null;
		double? p90Err = null;
		double? maxErr = null;
		if (allAbsErrorsMs.Count > 0)
		{
			allAbsErrorsMs.Sort();
			medianErr = Math.Round(allAbsErrorsMs[allAbsErrorsMs.Count / 2], 1);
			p90Err = Math.Round(allAbsErrorsMs[(int)((allAbsErrorsMs.Count - 1) * 0.9)], 1);
			maxErr = Math.Round(allAbsErrorsMs[^1], 1);
		}

		// Surface the worst-drifting lines first so Claude immediately sees where to investigate.
		var worstLines = lineSummaries
			.OrderByDescending(l => l.MedianPhaseErrMs)
			.ThenByDescending(l => l.MaxPhaseErrMs)
			.Take(Math.Clamp(worstCount, 1, 50))
			.ToList();

		// Overshoot = predicted song runs past the audio file end; leftover = audio continues after last predicted beat.
		double overshoot = duration > 0.0 ? Math.Max(0.0, lastBeatEnd - duration) : 0.0;
		double leftover = lastOnset > 0.0 ? Math.Max(0.0, lastOnset - lastBeatEnd) : 0.0;

		return new SegmentEvaluation(
			segment.SegmentIndex,
			segment.AudioName,
			segment.AudioDurationSeconds.HasValue ? Math.Round(segment.AudioDurationSeconds.Value, 3) : null,
			Math.Round(lastBeatEnd, 3),
			Math.Round(lastOnset, 3),
			Math.Round(overshoot, 3),
			Math.Round(leftover, 3),
			bpmChanges,
			medianErr,
			p90Err,
			maxErr,
			worstLines
		);
	}

	/// <summary>
	/// Summarizes pre-detected default onsets inside [startSeconds, endSeconds]:
	/// onset rate, median inter-onset interval (IOI), implied IOI BPM, quiet gaps >= 0.6s,
	/// and the 25 strongest onsets in chronological order.
	/// </summary>
	public static JsonObject InspectWindow(AutoSyncSegment segment, double startSeconds, double endSeconds)
	{
		var window = segment.Onsets
			.Where(o => o.TimeSeconds >= startSeconds && o.TimeSeconds <= endSeconds)
			.ToList();

		double span = Math.Max(0.001, endSeconds - startSeconds);
		var iois = new List<double>(Math.Max(0, window.Count - 1));
		var quietGaps = new JsonArray();

		for (int i = 1; i < window.Count; i++)
		{
			double gap = window[i].TimeSeconds - window[i - 1].TimeSeconds;
			iois.Add(gap);
			// Gaps >= 0.6s highlight musical rests, intros, breakdowns, or quiet sections missed by the global threshold.
			if (gap >= 0.6)
				quietGaps.Add(new JsonArray(
					Math.Round(window[i - 1].TimeSeconds, 3),
					Math.Round(window[i].TimeSeconds, 3),
					Math.Round(gap, 3)
				));
		}

		double? medianIoi = null;
		if (iois.Count > 0)
		{
			iois.Sort();
			medianIoi = Math.Round(iois[iois.Count / 2], 4);
		}

		// Cap to top 25 strongest onsets to keep tool-result token count small while showing the main rhythmic grid.
		var topOnsets = new JsonArray();
		foreach (var o in window.OrderByDescending(o => o.Strength).Take(25).OrderBy(o => o.TimeSeconds))
			topOnsets.Add(new JsonArray(Math.Round(o.TimeSeconds, 3), Math.Round(o.Strength, 3)));

		return new JsonObject
		{
			["seg"] = segment.SegmentIndex,
			["window"] = new JsonArray(Math.Round(startSeconds, 3), Math.Round(endSeconds, 3)),
			["onsets"] = window.Count,
			["ratePerSec"] = Math.Round(window.Count / span, 2),
			["medianIoiSec"] = medianIoi,
			["impliedIoiBpm"] = medianIoi is > 0.05 ? Math.Round(60.0 / medianIoi.Value, 1) : null,
			["quietGaps_startEndGapSec"] = quietGaps,
			["strongestOnsets_tStrength"] = topOnsets
		};
	}

	/// <summary>Convenience wrapper that slices a segment's default onsets and delegates to <see cref="FitTempoOnOnsets"/>.</summary>
	public static List<TempoFitCandidate> FitLocalTempo(
		AutoSyncSegment segment,
		double startSeconds,
		double endSeconds,
		double minBpm,
		double maxBpm,
		int topK = 5
	)
	{
		var window = segment.Onsets
			.Where(o => o.TimeSeconds >= startSeconds && o.TimeSeconds <= endSeconds)
			.ToList();
		return FitTempoOnOnsets(window, startSeconds, minBpm, maxBpm, topK);
	}

	/// <summary>
	/// Two-stage (coarse 0.5 BPM -> fine 0.05 BPM) harmonic phase-coherence tempo search over an onset list.
	/// Used by both <c>fit_local_tempo</c> and <c>inspect_wav_window</c>.
	/// </summary>
	public static List<TempoFitCandidate> FitTempoOnOnsets(
		List<AutoSyncOnset> window,
		double startSeconds,
		double minBpm,
		double maxBpm,
		int topK = 5
	)
	{
		if (window.Count < 3)
			return [];

		double lo = Math.Clamp(minBpm, 25.0, 300.0);
		double hi = Math.Clamp(maxBpm, lo, 320.0);
		int clampedTopK = Math.Clamp(topK, 1, 15);

		double totalWeight = window.Sum(o => Math.Max(0.05, o.Strength));
		var coarse = new List<(double Bpm, double Score, double Anchor)>();

		// Stage 1: Coarse scan across [lo, hi] in 0.5 BPM steps.
		for (double bpm = lo; bpm <= hi + 1e-6; bpm += 0.5)
		{
			var (score, anchor) = ScoreTempo(window, totalWeight, bpm, startSeconds);
			coarse.Add((bpm, score, anchor));
		}

		// Collect local maxima on the coarse score curve (avoids returning clustered near-duplicate BPMs).
		var peakIndices = new List<int>();
		for (int i = 0; i < coarse.Count; i++)
		{
			double s = coarse[i].Score;
			bool leftOk = i == 0 || s >= coarse[i - 1].Score;
			bool rightOk = i == coarse.Count - 1 || s >= coarse[i + 1].Score;
			if (leftOk && rightOk)
				peakIndices.Add(i);
		}

		// Stage 2: Fine-refine each top peak in 0.05 BPM steps with 1.5 BPM non-maximum suppression.
		var refined = new List<TempoFitCandidate>();
		foreach (int idx in peakIndices.OrderByDescending(i => coarse[i].Score).Take(clampedTopK * 4))
		{
			double center = coarse[idx].Bpm;
			double bestBpm = center;
			double bestScore = coarse[idx].Score;
			double bestAnchor = coarse[idx].Anchor;

			for (double bpm = Math.Max(lo, center - 0.5); bpm <= Math.Min(hi, center + 0.5) + 1e-6; bpm += 0.05)
			{
				var (score, anchor) = ScoreTempo(window, totalWeight, bpm, startSeconds);
				if (score > bestScore)
				{
					bestBpm = bpm;
					bestScore = score;
					bestAnchor = anchor;
				}
			}

			if (refined.Any(c => Math.Abs(c.Bpm - bestBpm) < 1.5))
				continue;

			int matched = CountMatchedOnsets(window, bestBpm, bestAnchor);
			refined.Add(new TempoFitCandidate(
				Math.Round(bestBpm, 2),
				Math.Round(bestScore, 3),
				Math.Round(bestAnchor, 3),
				matched,
				window.Count
			));
			if (refined.Count >= clampedTopK)
				break;
		}

		return refined;
	}

	/// <summary>
	/// Scores how well onsets lock to a candidate BPM using circular (Rayleigh) phase coherence:
	/// each onset is mapped to a unit vector at angle <c>2*pi*(t - start)/period</c> weighted by strength.
	/// - <c>r1</c> (fundamental resultant length, 0..1) peaks when onsets land on quarter-note beats.
	/// - <c>r2</c> (2nd harmonic resultant length, 0..1) gives partial credit for steady eighth-note subdivisions
	///   so rock/piano grooves with strong off-beats still score cleanly.
	/// - <c>atan2(s1, c1)</c> recovers the circular mean phase, giving the first beat <c>AnchorSeconds</c>.
	/// </summary>
	private static (double Score, double AnchorSeconds) ScoreTempo(
		List<AutoSyncOnset> window,
		double totalWeight,
		double bpm,
		double startSeconds
	)
	{
		double period = 60.0 / bpm;
		double twoPiOverP = 2.0 * Math.PI / period;
		double c1 = 0.0, s1 = 0.0;
		double c2 = 0.0, s2 = 0.0;

		foreach (var o in window)
		{
			double w = Math.Max(0.05, o.Strength);
			double phase = (o.TimeSeconds - startSeconds) * twoPiOverP;
			c1 += w * Math.Cos(phase);
			s1 += w * Math.Sin(phase);
			c2 += w * Math.Cos(2.0 * phase);
			s2 += w * Math.Sin(2.0 * phase);
		}

		double r1 = Math.Sqrt(c1 * c1 + s1 * s1) / totalWeight;
		double r2 = Math.Sqrt(c2 * c2 + s2 * s2) / totalWeight;
		double score = (r1 + 0.35 * r2) / 1.35;

		double meanAngle = Math.Atan2(s1, c1);
		if (meanAngle < 0.0)
			meanAngle += 2.0 * Math.PI;
		double anchor = startSeconds + (meanAngle / (2.0 * Math.PI)) * period;
		return (score, anchor);
	}

	/// <summary>Counts how many onsets in <paramref name="window"/> fall within +/-45ms of the beat grid defined by (bpm, anchor).</summary>
	private static int CountMatchedOnsets(List<AutoSyncOnset> window, double bpm, double anchorSeconds)
	{
		double period = 60.0 / bpm;
		int matched = 0;
		foreach (var o in window)
		{
			double beatsFromAnchor = (o.TimeSeconds - anchorSeconds) / period;
			double dist = Math.Abs(beatsFromAnchor - Math.Round(beatsFromAnchor)) * period;
			if (dist <= MatchToleranceSeconds)
				matched++;
		}
		return matched;
	}

	/// <summary>
	/// O(log N) binary search for the onset closest to <paramref name="beatSec"/>, returning the
	/// signed difference <c>onsetTime - beatSec</c> (requires <paramref name="onsets"/> sorted ascending).
	/// </summary>
	private static double NearestOnsetSignedDeltaSeconds(List<AutoSyncOnset> onsets, double beatSec)
	{
		int low = 0;
		int high = onsets.Count;
		while (low < high)
		{
			int mid = (low + high) >>> 1;
			if (onsets[mid].TimeSeconds < beatSec) low = mid + 1; else high = mid;
		}

		double bestDelta = double.MaxValue;
		if (low < onsets.Count)
			bestDelta = onsets[low].TimeSeconds - beatSec;
		if (low > 0)
		{
			double prevDelta = onsets[low - 1].TimeSeconds - beatSec;
			if (Math.Abs(prevDelta) < Math.Abs(bestDelta))
				bestDelta = prevDelta;
		}
		return bestDelta;
	}

	private static string PreviewLyric(string lyric)
	{
		string trimmed = lyric.Replace('\r', ' ').Replace('\n', ' ').Trim();
		return trimmed.Length <= 42 ? trimmed : trimmed[..39] + "...";
	}
}
