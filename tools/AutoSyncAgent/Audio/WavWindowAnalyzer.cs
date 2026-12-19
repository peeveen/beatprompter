using System.Text.Json;
using System.Text.Json.Nodes;
using BeatPrompter.AutoSyncAgent.Models;
using BeatPrompter.AutoSyncAgent.Tools;

namespace BeatPrompter.AutoSyncAgent.Audio;

/// <summary>
/// High-sensitivity, window-local DSP audio analyzer invoked by <c>inspect_wav_window</c>,
/// <c>evaluate_bpm_plan(sensitiveWavWindow)</c>, and <c>fit_local_tempo(sensitiveWavWindow)</c>.
///
/// Why BeatPrompter's default whole-song onset detector misses quiet intros:
///   The default detector normalizes flux against the WHOLE SONG's global maximum (e.g. a loud rock chorus
///   at -6 dBFS). A quiet solo piano intro at -31 dBFS sits below 8% of that global peak and produces zero
///   default onsets. Analyzing a <= 60s slice locally — using the 95th percentile of active flux inside
///   just that window — recovers soft piano/acoustic notes cleanly even when loud drums enter near the
///   end of the window.
/// </summary>
public static class WavWindowAnalyzer
{
	// Hard cap keeps WAV reads, FFT latency, and tool-output token counts bounded.
	private const double MaxWindowSeconds = 60.0;

	// Short-Time Fourier Transform (STFT) parameters (~23ms frame = 1024 samples @ 44.1kHz, 10ms hop -> 100 fps).
	private const double TargetWindowSeconds = 0.023;
	private const double HopSeconds = 0.010;

	// Log compression factor ln(1 + gamma * |X[k]|): compresses loud/quiet dynamic range so soft harmonic
	// attacks (piano, guitar) remain visible alongside sharp percussive hits.
	private const double LogGamma = 500.0;

	// Adaptive threshold compares each frame's flux against a +/-0.45s rolling mean (0.9s context window).
	private const double LocalMeanRadiusSeconds = 0.45;

	// Non-maximum suppression radius: at most one onset peak per +/-70ms (prevents double-triggering a single note).
	private const double PeakRadiusSeconds = 0.07;

	/// <summary>
	/// Full diagnostic analysis for <c>inspect_wav_window</c>:
	///   1. Coarse RMS dBFS loudness profile (up to 40 buckets) + active span above <paramref name="noiseFloorDb"/>
	///      (distinguishes true digital silence from soft instrumentation).
	///   2. Window-local high-sensitivity spectral-flux onset detection.
	///   3. Local harmonic tempo fit directly over the sensitive onsets.
	/// </summary>
	public static JsonObject Analyze(
		AutoSyncSegment segment,
		double startSeconds,
		double endSeconds,
		double minBpm,
		double maxBpm,
		double minRelativeStrength,
		double localMeanRatio,
		double noiseFloorDb,
		int maxOnsets,
		JsonSerializerOptions serializerOptions
	)
	{
		if (endSeconds - startSeconds > MaxWindowSeconds)
			endSeconds = startSeconds + MaxWindowSeconds;

		var wav = WavWindowReader.ReadMonoWindow(segment.AudioFilePath, startSeconds, endSeconds);
		if (wav.Samples.Length == 0)
			return new JsonObject
			{
				["seg"] = segment.SegmentIndex,
				["window"] = new JsonArray(Math.Round(startSeconds, 3), Math.Round(endSeconds, 3)),
				["error"] = "Window lies outside audio duration."
			};

		// 1. Coarse RMS dBFS loudness profile (<= 40 buckets rounded up to 0.25s steps for compact JSON output).
		double bucketSec = Math.Max(0.25, Math.Ceiling((wav.DurationSeconds / 40.0) * 4.0) / 4.0);
		int bucketSamples = Math.Max(1, (int)Math.Round(bucketSec * wav.SampleRate));
		var rmsBuckets = new List<double>();
		double? firstActive = null;
		double? lastActive = null;
		double peakDb = -96.0;

		for (int offset = 0; offset < wav.Samples.Length; offset += bucketSamples)
		{
			int count = Math.Min(bucketSamples, wav.Samples.Length - offset);
			double sumSq = 0.0;
			for (int i = 0; i < count; i++)
			{
				float s = wav.Samples[offset + i];
				sumSq += s * s;
			}
			double rms = Math.Sqrt(sumSq / count);
			// 20 * log10(rms) yields dBFS where 0 dBFS = full-scale sine/DC and -96 dBFS ~ 16-bit silence floor.
			double db = rms > 1e-5 ? 20.0 * Math.Log10(rms) : -96.0;
			rmsBuckets.Add(db);
			if (db > peakDb)
				peakDb = db;
			if (db > noiseFloorDb)
			{
				double tStart = wav.StartSeconds + (double)offset / wav.SampleRate;
				double tEnd = wav.StartSeconds + (double)(offset + count) / wav.SampleRate;
				firstActive ??= tStart;
				lastActive = tEnd;
			}
		}

		var sortedDb = rmsBuckets.OrderBy(v => v).ToList();
		double medianDb = sortedDb[sortedDb.Count / 2];

		// 2. Window-locally-normalized high-sensitivity spectral flux.
		var sensitiveOnsets = DetectSensitiveOnsets(
			wav,
			minRelativeStrength,
			localMeanRatio,
			noiseFloorDb
		);

		// 3. Harmonic tempo fit directly on the sensitive onsets.
		var candidates = SyncTimelineEvaluator.FitTempoOnOnsets(
			sensitiveOnsets,
			wav.StartSeconds,
			minBpm,
			maxBpm,
			topK: 4
		);

		// Include default onset count in the same span so Claude can immediately see how many onsets were missed.
		int defaultCount = segment.Onsets.Count(o => o.TimeSeconds >= wav.StartSeconds && o.TimeSeconds <= wav.StartSeconds + wav.DurationSeconds);

		var rmsArr = new JsonArray();
		foreach (double db in rmsBuckets)
			rmsArr.Add((int)Math.Round(db));

		var onsetsArr = new JsonArray();
		int limit = Math.Clamp(maxOnsets, 10, 120);
		IEnumerable<AutoSyncOnset> selected = sensitiveOnsets.Count <= limit
			? sensitiveOnsets
			: sensitiveOnsets.OrderByDescending(o => o.Strength).Take(limit).OrderBy(o => o.TimeSeconds);
		foreach (var o in selected)
			onsetsArr.Add(new JsonArray(Math.Round(o.TimeSeconds, 3), Math.Round(o.Strength, 3)));

		return new JsonObject
		{
			["seg"] = segment.SegmentIndex,
			["window"] = new JsonArray(Math.Round(wav.StartSeconds, 3), Math.Round(wav.StartSeconds + wav.DurationSeconds, 3)),
			["sampleRate"] = wav.SampleRate,
			["peakDb"] = Math.Round(peakDb, 1),
			["medianDb"] = Math.Round(medianDb, 1),
			["activeSpanSec"] = firstActive.HasValue ? new JsonArray(Math.Round(firstActive.Value, 3), Math.Round(lastActive!.Value, 3)) : null,
			["rmsStepSec"] = Math.Round(bucketSec, 2),
			["rmsProfileDb"] = rmsArr,
			["defaultOnsetCount"] = defaultCount,
			["sensitiveOnsetCount"] = sensitiveOnsets.Count,
			["sensitiveOnsets_tStrength"] = onsetsArr,
			["localTempoCandidates"] = JsonSerializer.SerializeToNode(candidates, serializerOptions)
		};
	}

	/// <summary>
	/// Lightweight entry point used by <see cref="SyncToolbox"/> to populate its <c>sensitiveWavWindow</c> cache
	/// for <c>evaluate_bpm_plan</c> and <c>fit_local_tempo</c>.
	/// </summary>
	public static List<AutoSyncOnset> DetectSensitiveOnsetsForWindow(
		AutoSyncSegment segment,
		double startSeconds,
		double endSeconds,
		double minRelativeStrength = 0.03,
		double localMeanRatio = 1.20,
		double noiseFloorDb = -55.0
	)
	{
		if (endSeconds - startSeconds > MaxWindowSeconds)
			endSeconds = startSeconds + MaxWindowSeconds;
		var wav = WavWindowReader.ReadMonoWindow(segment.AudioFilePath, startSeconds, endSeconds);
		return wav.Samples.Length == 0
			? []
			: DetectSensitiveOnsets(wav, minRelativeStrength, localMeanRatio, noiseFloorDb);
	}

	/// <summary>
	/// Runs Hann-windowed STFT -> half-wave-rectified log-magnitude spectral flux -> adaptive peak picking.
	/// </summary>
	private static List<AutoSyncOnset> DetectSensitiveOnsets(
		WavWindowSamples wav,
		double minRelativeStrength,
		double localMeanRatio,
		double noiseFloorDb
	)
	{
		int fftSize = NextPowerOfTwo((int)Math.Round(TargetWindowSeconds * wav.SampleRate));
		fftSize = Math.Clamp(fftSize, 256, 4096);
		int hopSize = Math.Max(1, (int)Math.Round(HopSeconds * wav.SampleRate));
		int frameCount = (wav.Samples.Length - fftSize) / hopSize + 1;
		if (frameCount < 3)
			return [];

		// Precompute symmetric Hann window to reduce spectral leakage at FFT frame boundaries.
		int halfBins = fftSize / 2;
		var hann = new double[fftSize];
		for (int i = 0; i < fftSize; i++)
			hann[i] = 0.5 * (1.0 - Math.Cos(2.0 * Math.PI * i / (fftSize - 1)));

		var fft = new Radix2Fft(fftSize);
		var re = new double[fftSize];
		var im = new double[fftSize];
		var prevLogMag = new double[halfBins + 1];
		var flux = new double[frameCount];
		var frameDb = new double[frameCount];
		var activeFlux = new List<double>(frameCount);

		double localMax = 0.0;
		for (int f = 0; f < frameCount; f++)
		{
			int baseIdx = f * hopSize;
			double sumSq = 0.0;
			for (int i = 0; i < fftSize; i++)
			{
				double s = wav.Samples[baseIdx + i];
				sumSq += s * s;
				re[i] = s * hann[i];
				im[i] = 0.0;
			}
			double rms = Math.Sqrt(sumSq / fftSize);
			frameDb[f] = rms > 1e-5 ? 20.0 * Math.Log10(rms) : -96.0;

			fft.Transform(re, im);

			// Positive-only spectral flux: sum increases in log magnitude across positive frequency bins (1..N/2).
			// Half-wave rectification (diff > 0) responds to note attacks while ignoring note decays.
			double frameFlux = 0.0;
			for (int k = 1; k <= halfBins; k++)
			{
				double mag = Math.Sqrt(re[k] * re[k] + im[k] * im[k]);
				double logMag = Math.Log(1.0 + LogGamma * mag);
				double diff = logMag - prevLogMag[k];
				if (diff > 0.0)
					frameFlux += diff;
				prevLogMag[k] = logMag;
			}

			// Frame 0 has no previous spectrum, so zero its flux to prevent a fake onset at window start.
			if (f == 0)
				frameFlux = 0.0;

			flux[f] = frameFlux;
			if (frameDb[f] > noiseFloorDb)
			{
				if (frameFlux > localMax)
					localMax = frameFlux;
				if (frameFlux > 0.0)
					activeFlux.Add(frameFlux);
			}
		}

		if (localMax <= 0.0 || activeFlux.Count == 0)
			return [];

		// Use the 95th percentile (not 100% max) for the floor threshold so a single loud drum hit
		// entering at the end of a quiet intro window cannot drown out all the soft piano notes before it.
		activeFlux.Sort();
		double p95Flux = activeFlux[(int)((activeFlux.Count - 1) * 0.95)];

		// Prefix sums let us compute any frame's rolling local mean in O(1) time.
		var prefix = new double[frameCount + 1];
		for (int i = 0; i < frameCount; i++)
			prefix[i + 1] = prefix[i] + flux[i];

		int meanRadius = Math.Max(1, (int)Math.Round(LocalMeanRadiusSeconds * wav.SampleRate / hopSize));
		int peakRadius = Math.Max(1, (int)Math.Round(PeakRadiusSeconds * wav.SampleRate / hopSize));
		double minVal = Math.Clamp(minRelativeStrength, 0.005, 0.5) * p95Flux;
		double ratio = Math.Clamp(localMeanRatio, 1.05, 3.0);
		double hopSec = (double)hopSize / wav.SampleRate;
		// Timestamp each frame at its center (not left edge) to match BeatPrompter's onset alignment.
		double centerOffsetSec = (fftSize * 0.5) / wav.SampleRate;

		var onsets = new List<AutoSyncOnset>();
		for (int f = 1; f < frameCount - 1; f++)
		{
			double val = flux[f];
			if (frameDb[f] <= noiseFloorDb || val < minVal)
				continue;

			int from = Math.Max(0, f - meanRadius);
			int to = Math.Min(frameCount, f + meanRadius + 1);
			double localMean = (prefix[to] - prefix[from]) / (to - from);
			if (val < ratio * localMean)
				continue;

			if (!IsLocalMaximum(flux, f, peakRadius))
				continue;

			double t = wav.StartSeconds + f * hopSec + centerOffsetSec;
			// Normalize reported strength to [0..1] against localMax so callers can still spot louder peaks (e.g. snare hits).
			onsets.Add(new AutoSyncOnset(t, val / localMax));
		}

		return onsets;
	}

	/// <summary>True when <c>flux[index]</c> is the strict (left-tie-breaking) maximum within +/-<paramref name="radius"/> frames.</summary>
	private static bool IsLocalMaximum(double[] flux, int index, int radius)
	{
		double val = flux[index];
		int from = Math.Max(0, index - radius);
		int to = Math.Min(flux.Length - 1, index + radius);
		for (int i = from; i <= to; i++)
		{
			if (i == index)
				continue;
			if (flux[i] > val || (flux[i] == val && i < index))
				return false;
		}
		return true;
	}

	private static int NextPowerOfTwo(int v)
	{
		int p = 1;
		while (p < v)
			p <<= 1;
		return p;
	}
}
