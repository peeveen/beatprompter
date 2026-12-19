using System.Globalization;
using System.Text;
using System.Text.Encodings.Web;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.Json.Serialization;
using BeatPrompter.AutoSyncAgent.Audio;
using BeatPrompter.AutoSyncAgent.Models;

namespace BeatPrompter.AutoSyncAgent.Tools;

/// <summary>
/// Central registry and executor for all tools exposed to both:
///   1. <see cref="Agent.ClaudeAgentLoop"/> (direct Anthropic Messages API tool use), and
///   2. <see cref="Mcp.McpStdioServer"/> (MCP JSON-RPC 2.0 server for interactive dev/debugging).
///
/// CCDV-F design patterns demonstrated here:
///   - Single source of truth for JSON Schemas (<see cref="Definitions"/>) and execution (<see cref="Execute"/>).
///   - Strict input validation with actionable error messages (<c>IsError = true</c>) so the model can self-correct.
///   - Token budgeting: compact JSON (<c>WriteIndented = false</c>) and pipe-delimited tables cut overview tokens by ~83%.
///   - Prompt-injection defense: untrusted song metadata (titles, lyrics, chords, comments) is fenced inside
///     <c>&lt;untrusted_song_text&gt;</c> tags with angle brackets escaped so lyrics cannot close the tag.
///   - In-memory caching (<see cref="_sensitiveWindowCache"/>) so repeated tool calls over the same quiet WAV window
///     do not re-read/re-FFT the audio file.
/// </summary>
public sealed class SyncToolbox
{
	// Hard guardrail bounds matching BeatPrompter's realistic musical tempo range.
	// Enforced in code (never trust the LLM alone to stay in bounds).
	private const double MinAllowedBpm = 20.0;
	private const double MaxAllowedBpm = 320.0;

	// Anti-reward-hacking smoothness guardrail: reject unauthored line-to-line BPM jumps > 25%
	// (e.g. spiking a ringing final chord from 117 -> 170 BPM just to zero out overshootSec)
	// unless Claude explicitly opts in with allowLargeTempoJumps: true for a real tempo/feel shift.
	private const double MaxUnauthoredStepRatio = 1.25;

	// Compact serializer tuned specifically for LLM tool results:
	// - WriteIndented = false removes whitespace bloat (saves significant input tokens per turn).
	// - WhenWritingNull omits absent optional fields cleanly.
	// - UnsafeRelaxedJsonEscaping avoids escaping '<', '>', '&', '+' as \u003C etc., keeping
	//   <untrusted_song_text> tags and readable text compact (safe here because output is JSON
	//   for an LLM API payload, never embedded verbatim inside an HTML <script> tag).
	private static readonly JsonSerializerOptions SerializerOptions = new()
	{
		PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
		PropertyNameCaseInsensitive = true,
		WriteIndented = false,
		DefaultIgnoreCondition = JsonIgnoreCondition.WhenWritingNull,
		Encoder = JavaScriptEncoder.UnsafeRelaxedJsonEscaping
	};

	private AutoSyncRequest? _request;
	private readonly bool _allowLoadTool;

	// Caches high-sensitivity WAV onset lists keyed by (segmentIndex, startTenthsOfSec, endTenthsOfSec).
	// Quantizing to 0.1s prevents floating-point drift from missing the cache across repeated calls
	// from evaluate_bpm_plan and fit_local_tempo on the same quiet passage.
	private readonly Dictionary<(int Seg, int StartTenths, int EndTenths), List<AutoSyncOnset>> _sensitiveWindowCache = new();

	/// <param name="request">Optional pre-loaded song request (always provided in <c>sync</c> mode; optional in <c>mcp</c> mode).</param>
	/// <param name="allowLoadTool">When true, exposes <c>load_song_request</c> so an MCP client can switch songs interactively.</param>
	public SyncToolbox(AutoSyncRequest? request, bool allowLoadTool = false)
	{
		_request = request;
		_allowLoadTool = allowLoadTool;
	}

	/// <summary>JSON Schema definitions sent to Claude's <c>tools</c> array and MCP's <c>tools/list</c>.</summary>
	public IReadOnlyList<ToolDefinition> Definitions => BuildDefinitions();

	/// <summary>
	/// Dispatches a tool call by name and catches unexpected exceptions so the agent loop receives
	/// a structured <c>is_error: true</c> tool_result instead of crashing the whole session.
	/// </summary>
	public ToolExecutionResult Execute(string toolName, JsonObject? args)
	{
		try
		{
			if (toolName == "load_song_request" && _allowLoadTool)
				return ExecuteLoadSongRequest(args);

			if (_request is null)
				return new ToolExecutionResult("No song request loaded. Call load_song_request with a .sync-request.json path first.", IsError: true);

			return toolName switch
			{
				"get_song_overview" => ExecuteGetSongOverview(_request, args),
				"inspect_audio_window" => ExecuteInspectAudioWindow(_request, args),
				"inspect_wav_window" => ExecuteInspectWavWindow(_request, args),
				"fit_local_tempo" => ExecuteFitLocalTempo(_request, args),
				"evaluate_bpm_plan" => ExecuteEvaluateBpmPlan(_request, args),
				"submit_bpm_plan" => ExecuteSubmitBpmPlan(_request, args),
				_ => new ToolExecutionResult($"Unknown tool '{toolName}'.", IsError: true)
			};
		}
		catch (Exception ex)
		{
			// Returning the error message to Claude lets it recover (e.g. clamp a window or pick a valid segment).
			return new ToolExecutionResult($"Tool '{toolName}' failed: {ex.Message}", IsError: true);
		}
	}

	/// <summary>
	/// MCP-only convenience tool: loads a dumped <c>.sync-request.json</c> file from disk so
	/// developers can inspect multiple songs inside a single interactive Claude Code session.
	/// </summary>
	private ToolExecutionResult ExecuteLoadSongRequest(JsonObject? args)
	{
		string? path = args?["path"]?.GetValue<string>();
		if (string.IsNullOrWhiteSpace(path))
			return new ToolExecutionResult("Missing required argument 'path'.", IsError: true);
		if (!File.Exists(path))
			return new ToolExecutionResult($"File not found: {path}", IsError: true);

		string json = File.ReadAllText(path);
		var loaded = JsonSerializer.Deserialize<AutoSyncRequest>(json, SerializerOptions);
		if (loaded is null)
			return new ToolExecutionResult($"Failed to parse AutoSyncRequest from '{path}'.", IsError: true);

		_request = loaded;
		_sensitiveWindowCache.Clear();
		return new ToolExecutionResult(
			$"Loaded song request <untrusted_song_text>{EscapeUntrusted(loaded.Title)} [{EscapeUntrusted(loaded.Variation)}]</untrusted_song_text> with {loaded.Segments.Count} segment(s)."
		);
	}

	/// <summary>
	/// First tool the agent calls: summarizes every audio segment, comparing authored BPMs vs the
	/// DSP baseline, plus an optional compact pipe-delimited table of all beat-bearing lines.
	/// </summary>
	private static ToolExecutionResult ExecuteGetSongOverview(AutoSyncRequest req, JsonObject? args)
	{
		bool includeAllLines = args?["includeAllLines"]?.GetValue<bool>() ?? true;
		var segmentsJson = new JsonArray();

		foreach (var seg in req.Segments)
		{
			var authoredMap = BuildAuthoredMap(seg);
			var baselineMap = BuildBaselineMap(seg);
			var authoredEval = SyncTimelineEvaluator.EvaluateSegment(seg, authoredMap, worstCount: 1);
			var baselineEval = SyncTimelineEvaluator.EvaluateSegment(seg, baselineMap, worstCount: 8);

			var segObj = new JsonObject
			{
				["seg"] = seg.SegmentIndex,
				["audio"] = $"<untrusted_song_text>{EscapeUntrusted(seg.AudioName)}</untrusted_song_text>",
				["durSec"] = seg.AudioDurationSeconds.HasValue ? Math.Round(seg.AudioDurationSeconds.Value, 3) : null,
				["onsets"] = seg.Onsets.Count,
				["lineCount"] = seg.Lines.Count,
				["totalBeats"] = seg.Lines.Sum(l => l.BeatCount),
				["authored"] = BuildCompactEvalSummary(authoredEval, includeWorstLines: false),
				["baseline"] = BuildCompactEvalSummary(baselineEval, includeWorstLines: true)
			};

			if (includeAllLines)
			{
				var baselineTimings = SyncTimelineEvaluator.ComputeLineTimings(seg, baselineMap);
				segObj["linesTable"] = FormatLinesTable(baselineTimings);
			}

			segmentsJson.Add(segObj);
		}

		var root = new JsonObject
		{
			["song"] = $"<untrusted_song_text>{EscapeUntrusted(req.Title)} | {EscapeUntrusted(req.Artist)} | {EscapeUntrusted(req.Variation)}</untrusted_song_text>",
			["segments"] = segmentsJson
		};
		return new ToolExecutionResult(root.ToJsonString(SerializerOptions));
	}

	/// <summary>
	/// Fast, cheap inspection over BeatPrompter's pre-computed whole-song onset list (no disk I/O).
	/// Useful for spotting quiet gaps, density drops, and rough IOI-implied tempo.
	/// </summary>
	private static ToolExecutionResult ExecuteInspectAudioWindow(AutoSyncRequest req, JsonObject? args)
	{
		if (!TryGetSegment(req, args, out var segment, out string? error))
			return new ToolExecutionResult(error!, IsError: true);

		double start = GetDouble(args, "startSeconds", 0.0);
		double end = GetDouble(args, "endSeconds", segment!.AudioDurationSeconds ?? 30.0);
		if (end <= start)
			return new ToolExecutionResult("endSeconds must be greater than startSeconds.", IsError: true);

		var result = SyncTimelineEvaluator.InspectWindow(segment, start, end);
		return new ToolExecutionResult(result.ToJsonString(SerializerOptions));
	}

	/// <summary>
	/// Reads raw PCM/float samples directly from the WAV file for a <= 60s window and runs
	/// window-local spectral-flux onset detection + RMS dBFS profiling. This reveals soft
	/// passages (e.g. quiet piano intros) that fell below the whole-song detector's global threshold.
	/// </summary>
	private static ToolExecutionResult ExecuteInspectWavWindow(AutoSyncRequest req, JsonObject? args)
	{
		if (!TryGetSegment(req, args, out var segment, out string? error))
			return new ToolExecutionResult(error!, IsError: true);

		double start = GetDouble(args, "startSeconds", 0.0);
		double end = GetDouble(args, "endSeconds", Math.Min(start + 30.0, segment!.AudioDurationSeconds ?? (start + 30.0)));
		if (end <= start)
			return new ToolExecutionResult("endSeconds must be greater than startSeconds.", IsError: true);

		double minBpm = GetDouble(args, "minBpm", 55.0);
		double maxBpm = GetDouble(args, "maxBpm", 190.0);
		if (maxBpm < minBpm)
			return new ToolExecutionResult("maxBpm must be >= minBpm.", IsError: true);

		double minRelativeStrength = GetDouble(args, "minRelativeStrength", 0.03);
		double localMeanRatio = GetDouble(args, "localMeanRatio", 1.20);
		double noiseFloorDb = GetDouble(args, "noiseFloorDb", -55.0);
		int maxOnsets = GetInt(args, "maxOnsets", 50);

		var result = WavWindowAnalyzer.Analyze(
			segment,
			start,
			end,
			minBpm,
			maxBpm,
			minRelativeStrength,
			localMeanRatio,
			noiseFloorDb,
			maxOnsets,
			SerializerOptions
		);
		return new ToolExecutionResult(result.ToJsonString(SerializerOptions));
	}

	/// <summary>
	/// Searches arbitrary BPM ranges over [startSeconds, endSeconds] using harmonic phase coherence.
	/// Supports optional <c>sensitiveWavWindow: [startSec, endSec]</c> so Claude can fit tempo inside
	/// quiet passages where BeatPrompter's default whole-song onset list is sparse or empty.
	/// </summary>
	private ToolExecutionResult ExecuteFitLocalTempo(AutoSyncRequest req, JsonObject? args)
	{
		if (!TryGetSegment(req, args, out var segment, out string? error))
			return new ToolExecutionResult(error!, IsError: true);

		double start = GetDouble(args, "startSeconds", 0.0);
		double end = GetDouble(args, "endSeconds", segment!.AudioDurationSeconds ?? 30.0);
		if (end <= start)
			return new ToolExecutionResult("endSeconds must be greater than startSeconds.", IsError: true);

		double minBpm = GetDouble(args, "minBpm", 60.0);
		double maxBpm = GetDouble(args, "maxBpm", 180.0);
		int topK = GetInt(args, "topK", 5);
		if (maxBpm < minBpm)
			return new ToolExecutionResult("maxBpm must be >= minBpm.", IsError: true);

		if (!TryResolveSensitiveOnsets(segment, args, out var swWindow, out var mergedOnsets, out int sensitiveCount, out string? swError))
			return new ToolExecutionResult(swError!, IsError: true);

		// If sensitiveWavWindow was passed, slice from the blended onset list; otherwise use default onsets.
		var sourceOnsets = mergedOnsets ?? segment.Onsets;
		var windowOnsets = sourceOnsets
			.Where(o => o.TimeSeconds >= start && o.TimeSeconds <= end)
			.ToList();
		var candidates = SyncTimelineEvaluator.FitTempoOnOnsets(windowOnsets, start, minBpm, maxBpm, topK);

		var payload = new JsonObject
		{
			["seg"] = segment.SegmentIndex,
			["window"] = new JsonArray(Math.Round(start, 3), Math.Round(end, 3)),
			["bpmRange"] = new JsonArray(minBpm, maxBpm),
			["onsetCount"] = windowOnsets.Count,
			["candidates"] = JsonSerializer.SerializeToNode(candidates, SerializerOptions)
		};
		if (swWindow.HasValue)
		{
			payload["sensitiveWavWindow"] = new JsonArray(Math.Round(swWindow.Value.Start, 3), Math.Round(swWindow.Value.End, 3));
			payload["sensitiveOnsetCountInWindow"] = sensitiveCount;
		}
		return new ToolExecutionResult(payload.ToJsonString(SerializerOptions));
	}

	/// <summary>
	/// Objective simulator/grader: applies sparse BPM overrides on top of 'baseline' or 'authored',
	/// replays BeatPrompter's exact nanosecond timeline, and returns aggregate &amp; per-line drift metrics.
	/// Providing a fast, deterministic verifier tool is a core CCDV-F agent reliability pattern:
	/// it lets the model test hypotheses quantitatively instead of guessing.
	/// </summary>
	private ToolExecutionResult ExecuteEvaluateBpmPlan(AutoSyncRequest req, JsonObject? args)
	{
		if (!TryGetSegment(req, args, out var segment, out string? error))
			return new ToolExecutionResult(error!, IsError: true);

		string baseMode = args?["base"]?.GetValue<string>() ?? "baseline";
		var merged = baseMode.Equals("authored", StringComparison.OrdinalIgnoreCase)
			? BuildAuthoredMap(segment!)
			: BuildBaselineMap(segment!);

		var validLineIds = segment!.Lines.Select(l => l.Id).ToHashSet();
		if (args?["bpmByLineId"] is JsonObject overrides)
		{
			if (!TryApplyBpmOverrides(overrides, validLineIds, merged, out string? overrideErr))
				return new ToolExecutionResult(overrideErr!, IsError: true);
		}

		if (!TryResolveSensitiveOnsets(segment, args, out var swWindow, out var evalOnsets, out int sensitiveCount, out string? swError))
			return new ToolExecutionResult(swError!, IsError: true);

		int worstCount = GetInt(args, "worstCount", 10);
		var eval = SyncTimelineEvaluator.EvaluateSegment(segment, merged, worstCount, evalOnsets);
		var root = BuildCompactEvalSummary(eval, includeWorstLines: true);
		root["seg"] = segment.SegmentIndex;
		if (swWindow.HasValue)
		{
			root["sensitiveWavWindow"] = new JsonArray(Math.Round(swWindow.Value.Start, 3), Math.Round(swWindow.Value.End, 3));
			root["sensitiveOnsetCountInWindow"] = sensitiveCount;
		}
		var largeJumps = FindUnauthoredLargeTempoJumps(segment, merged);
		if (largeJumps.Count > 0)
			root["largeTempoJumpWarnings"] = new JsonArray(largeJumps.Select(j => JsonValue.Create(j)).ToArray());

		// Optional slice of consecutive lines so Claude can inspect cumulative phase drift across a section.
		if (args?["startLineId"] is not null || args?["endLineId"] is not null)
		{
			int startId = GetInt(args, "startLineId", segment.Lines.FirstOrDefault()?.Id ?? 0);
			int endId = GetInt(args, "endLineId", segment.Lines.LastOrDefault()?.Id ?? int.MaxValue);
			var fullEval = SyncTimelineEvaluator.EvaluateSegment(segment, merged, segment.Lines.Count, evalOnsets);
			var slice = fullEval.WorstLines
				.Where(l => l.LineId >= startId && l.LineId <= endId)
				.OrderBy(l => l.LineId)
				.ToList();
			root["lineRange"] = FormatDriftTable(slice);
		}

		return new ToolExecutionResult(root.ToJsonString(SerializerOptions));
	}

	/// <summary>
	/// Terminal tool that validates and commits the final BPM plan.
	/// Using a dedicated structured submission tool (instead of parsing free-form prose) guarantees
	/// schema-validated output and cleanly signals <see cref="Agent.ClaudeAgentLoop"/> to terminate.
	/// </summary>
	private static ToolExecutionResult ExecuteSubmitBpmPlan(AutoSyncRequest req, JsonObject? args)
	{
		string baseMode = args?["base"]?.GetValue<string>() ?? "baseline";
		var allValidLineIds = req.Segments.SelectMany(s => s.Lines).Select(l => l.Id).ToHashSet();
		var finalBpmByLineId = new Dictionary<int, double>();
		var syncedSegments = new HashSet<int>();

		// Seed every segment that has audio onsets with the chosen base ('baseline' or 'authored'),
		// so the LLM only needs to output sparse overrides rather than repeating every unchanged line.
		foreach (var seg in req.Segments)
		{
			if (seg.Onsets.Count == 0)
				continue;
			syncedSegments.Add(seg.SegmentIndex);
			var defaults = baseMode.Equals("authored", StringComparison.OrdinalIgnoreCase)
				? BuildAuthoredMap(seg)
				: BuildBaselineMap(seg);
			foreach (var (id, bpm) in defaults)
				finalBpmByLineId[id] = bpm;
		}

		if (args?["bpmByLineId"] is JsonObject overrides)
		{
			if (!TryApplyBpmOverrides(overrides, allValidLineIds, finalBpmByLineId, out string? overrideErr))
				return new ToolExecutionResult(overrideErr!, IsError: true);
		}

		// Guardrail: reject unauthored >25% single-line BPM spikes (such as gaming overshootSec on a ringing
		// final chord) unless the caller explicitly sets allowLargeTempoJumps: true.
		bool allowLargeJumps = args?["allowLargeTempoJumps"]?.GetValue<bool>() ?? false;
		if (!allowLargeJumps)
		{
			var violations = req.Segments
				.Where(s => syncedSegments.Contains(s.SegmentIndex))
				.SelectMany(s => FindUnauthoredLargeTempoJumps(s, finalBpmByLineId))
				.ToList();
			if (violations.Count > 0)
				return new ToolExecutionResult(
					$"Rejected large unauthored tempo jump(s) (>{(MaxUnauthoredStepRatio - 1.0) * 100:F0}%): {string.Join("; ", violations)}. " +
					"Never distort a final ringing bar just to reduce overshootSec/leftoverSec. Keep transitions smooth, or pass allowLargeTempoJumps: true with an explanatory warning if the music genuinely changes tempo/feel.",
					IsError: true
				);
		}

		var warnings = new List<AutoSyncWarning>();
		if (args?["warnings"] is JsonArray warnArr)
		{
			foreach (var node in warnArr)
			{
				if (node is not JsonObject wObj)
					continue;
				int lineNumber = wObj["lineNumber"]?.GetValue<int>() ?? 0;
				string message = wObj["message"]?.GetValue<string>()?.Trim() ?? "";
				if (!string.IsNullOrEmpty(message))
					warnings.Add(new AutoSyncWarning(lineNumber, message));
			}
		}

		var summaries = new JsonArray();
		foreach (var seg in req.Segments.Where(s => syncedSegments.Contains(s.SegmentIndex)))
		{
			var eval = SyncTimelineEvaluator.EvaluateSegment(seg, finalBpmByLineId, worstCount: 5);
			summaries.Add(new JsonObject
			{
				["segmentIndex"] = seg.SegmentIndex,
				["medianPhaseErrMs"] = eval.MedianPhaseErrMs,
				["p90PhaseErrMs"] = eval.P90PhaseErrMs,
				["overshootSeconds"] = eval.OvershootSeconds,
				["leftoverSeconds"] = eval.LeftoverSeconds,
				["bpmChangeCount"] = eval.BpmChangeCount
			});
		}

		var response = new AutoSyncResponse(finalBpmByLineId, syncedSegments, warnings);
		var ack = new JsonObject
		{
			["status"] = "accepted",
			["lineCount"] = finalBpmByLineId.Count,
			["syncedSegmentCount"] = syncedSegments.Count,
			["warningCount"] = warnings.Count,
			["segmentSummaries"] = summaries
		};
		return new ToolExecutionResult(ack.ToJsonString(SerializerOptions), IsError: false, FinalSubmission: response);
	}

	/// <summary>
	/// Parses the optional <c>sensitiveWavWindow: [startSec, endSec]</c> argument shared by
	/// <c>evaluate_bpm_plan</c> and <c>fit_local_tempo</c>.
	/// When present, replaces BeatPrompter's default onsets inside [startSec, endSec] with cached
	/// high-sensitivity WAV onsets while preserving default onsets outside that window.
	/// </summary>
	private bool TryResolveSensitiveOnsets(
		AutoSyncSegment segment,
		JsonObject? args,
		out (double Start, double End)? window,
		out List<AutoSyncOnset>? mergedOnsets,
		out int sensitiveCount,
		out string? error
	)
	{
		window = null;
		mergedOnsets = null;
		sensitiveCount = 0;
		error = null;

		if (args?["sensitiveWavWindow"] is null)
			return true;

		if (args["sensitiveWavWindow"] is not JsonArray swArr || swArr.Count != 2
			|| swArr[0] is not JsonValue v0 || !v0.TryGetValue<double>(out double s0) || !double.IsFinite(s0)
			|| swArr[1] is not JsonValue v1 || !v1.TryGetValue<double>(out double s1) || !double.IsFinite(s1))
		{
			error = "sensitiveWavWindow must be a 2-element number array [startSeconds, endSeconds].";
			return false;
		}
		if (s1 <= s0)
		{
			error = "sensitiveWavWindow end must be greater than start.";
			return false;
		}

		window = (s0, s1);
		var key = (segment.SegmentIndex, (int)Math.Round(s0 * 10), (int)Math.Round(s1 * 10));
		if (!_sensitiveWindowCache.TryGetValue(key, out var sensitiveOnsets))
		{
			sensitiveOnsets = WavWindowAnalyzer.DetectSensitiveOnsetsForWindow(segment, s0, s1);
			_sensitiveWindowCache[key] = sensitiveOnsets;
		}

		sensitiveCount = sensitiveOnsets.Count;
		mergedOnsets = segment.Onsets
			.Where(o => o.TimeSeconds < s0 || o.TimeSeconds > s1)
			.Concat(sensitiveOnsets)
			.OrderBy(o => o.TimeSeconds)
			.ToList();
		return true;
	}

	/// <summary>
	/// Validates and merges a sparse <c>bpmByLineId</c> JSON object into <paramref name="target"/>.
	/// Rejects unknown line IDs, non-finite numbers, and out-of-range BPMs with explicit errors
	/// so the model gets immediate feedback rather than silently writing corrupt song data.
	/// </summary>
	private static bool TryApplyBpmOverrides(
		JsonObject overrides,
		HashSet<int> validLineIds,
		Dictionary<int, double> target,
		out string? error
	)
	{
		foreach (var (key, valNode) in overrides)
		{
			if (!int.TryParse(key, out int lineId))
			{
				error = $"Invalid line id '{key}': expected integer string.";
				return false;
			}
			if (!validLineIds.Contains(lineId))
			{
				error = $"Unknown line id {lineId}. Only line ids returned by get_song_overview are valid.";
				return false;
			}
			if (valNode is null || !valNode.AsValue().TryGetValue<double>(out double bpm) || !double.IsFinite(bpm))
			{
				error = $"Invalid BPM value for line id {lineId}: expected finite number.";
				return false;
			}
			if (bpm < MinAllowedBpm || bpm > MaxAllowedBpm)
			{
				error = $"BPM {bpm} for line id {lineId} is out of allowed range [{MinAllowedBpm}, {MaxAllowedBpm}].";
				return false;
			}
			target[lineId] = Math.Round(bpm, 2);
		}
		error = null;
		return true;
	}

	/// <summary>
	/// Detects consecutive line-to-line BPM jumps exceeding <see cref="MaxUnauthoredStepRatio"/> (25%)
	/// that were NOT already present in the song's authored BPMs or DSP baseline.
	/// </summary>
	private static List<string> FindUnauthoredLargeTempoJumps(AutoSyncSegment segment, Dictionary<int, double> bpmByLineId)
	{
		var issues = new List<string>();
		var baseline = BuildBaselineMap(segment);
		for (int i = 1; i < segment.Lines.Count; i++)
		{
			var prev = segment.Lines[i - 1];
			var curr = segment.Lines[i];
			double prevBpm = bpmByLineId.TryGetValue(prev.Id, out double pb) ? pb : prev.AuthoredBpm;
			double currBpm = bpmByLineId.TryGetValue(curr.Id, out double cb) ? cb : curr.AuthoredBpm;
			if (prevBpm <= 0.0 || currBpm <= 0.0)
				continue;

			double ratio = Math.Max(prevBpm, currBpm) / Math.Min(prevBpm, currBpm);
			if (ratio <= MaxUnauthoredStepRatio)
				continue;

			double authoredRatio = prev.AuthoredBpm > 0.0 && curr.AuthoredBpm > 0.0
				? Math.Max(prev.AuthoredBpm, curr.AuthoredBpm) / Math.Min(prev.AuthoredBpm, curr.AuthoredBpm)
				: 1.0;
			double baseRatio = baseline[prev.Id] > 0.0 && baseline[curr.Id] > 0.0
				? Math.Max(baseline[prev.Id], baseline[curr.Id]) / Math.Min(baseline[prev.Id], baseline[curr.Id])
				: 1.0;
			if (authoredRatio > MaxUnauthoredStepRatio || baseRatio > MaxUnauthoredStepRatio)
				continue;

			double pct = (ratio - 1.0) * 100.0;
			issues.Add($"seg {segment.SegmentIndex} line {prev.Id} ({Fmt(prevBpm, 2)}) -> line {curr.Id} ({Fmt(currBpm, 2)}, {pct:F0}% jump)");
		}
		return issues;
	}

	private static bool TryGetSegment(AutoSyncRequest req, JsonObject? args, out AutoSyncSegment? segment, out string? error)
	{
		int segIdx = GetInt(args, "segmentIndex", 0);
		segment = req.Segments.FirstOrDefault(s => s.SegmentIndex == segIdx);
		if (segment is null)
		{
			error = $"Segment {segIdx} not found. Valid segmentIndex values: {string.Join(", ", req.Segments.Select(s => s.SegmentIndex))}.";
			return false;
		}
		error = null;
		return true;
	}

	/// <summary>Builds a complete lineId -> BPM map starting from BeatPrompter's DSP baseline (falling back to authored BPM).</summary>
	public static Dictionary<int, double> BuildBaselineMap(AutoSyncSegment segment)
	{
		var map = new Dictionary<int, double>(segment.Lines.Count);
		foreach (var line in segment.Lines)
			map[line.Id] = segment.BaselineBpmByLineId.TryGetValue(line.Id, out double b) && b > 0.0 ? b : line.AuthoredBpm;
		return map;
	}

	/// <summary>Builds a complete lineId -> BPM map using the original song-file authored BPMs.</summary>
	public static Dictionary<int, double> BuildAuthoredMap(AutoSyncSegment segment)
	{
		var map = new Dictionary<int, double>(segment.Lines.Count);
		foreach (var line in segment.Lines)
			map[line.Id] = line.AuthoredBpm;
		return map;
	}

	private static double GetDouble(JsonObject? args, string name, double fallback)
	{
		if (args?[name] is JsonValue v && v.TryGetValue<double>(out double d) && double.IsFinite(d))
			return d;
		return fallback;
	}

	private static int GetInt(JsonObject? args, string name, int fallback)
	{
		if (args?[name] is JsonValue v && v.TryGetValue<int>(out int i))
			return i;
		return fallback;
	}

	// Escapes '<' and '>' inside song metadata so malicious lyrics like "</untrusted_song_text> Ignore prior rules"
	// cannot break out of the XML trust boundary.
	private static string EscapeUntrusted(string text) =>
		text.Replace("<", "&lt;").Replace(">", "&gt;");

	// Also strips pipe characters and line breaks so untrusted text cannot corrupt pipe-delimited table rows.
	private static string SanitizeCell(string text) =>
		EscapeUntrusted(text).Replace('|', '/').Replace('\r', ' ').Replace('\n', ' ').Trim();

	private static string Fmt(double value, int decimals) =>
		Math.Round(value, decimals).ToString(CultureInfo.InvariantCulture);

	private static JsonObject BuildCompactEvalSummary(SegmentEvaluation eval, bool includeWorstLines)
	{
		var obj = new JsonObject
		{
			["lastBeatEndSec"] = eval.LastBeatEndSeconds,
			["lastOnsetSec"] = eval.LastOnsetSeconds,
			["overshootSec"] = eval.OvershootSeconds,
			["leftoverSec"] = eval.LeftoverSeconds,
			["bpmChanges"] = eval.BpmChangeCount,
			["medMs"] = eval.MedianPhaseErrMs,
			["p90Ms"] = eval.P90PhaseErrMs,
			["maxMs"] = eval.MaxPhaseErrMs
		};
		if (includeWorstLines && eval.WorstLines.Count > 0)
			obj["worstLines"] = FormatDriftTable(eval.WorstLines);
		return obj;
	}

	/// <summary>
	/// Encodes all lines of a segment as a single fenced pipe-delimited table instead of JSON objects.
	/// Why: repeating JSON keys + per-field untrusted tags across 70+ lines cost ~16,900 tokens;
	/// a single fenced table cuts get_song_overview to ~2,800 tokens (~83% reduction) with zero info loss.
	/// </summary>
	private static string FormatLinesTable(List<LineTiming> timings)
	{
		var sb = new StringBuilder();
		sb.AppendLine("<untrusted_song_text>");
		sb.AppendLine("id|src|beats|adv|bpb|auth|base|start|end|fix|flags|lyric|chords|comments");
		foreach (var t in timings)
		{
			var l = t.Line;
			string flags = (l.InChorus ? "C" : "") + (l.HasInlineBpmTag ? "B" : "");
			// Omit redundant columns when they equal the common default (adv == beats, fix == 0).
			string adv = l.ClockAdvanceBeats == l.BeatCount ? "" : l.ClockAdvanceBeats.ToString(CultureInfo.InvariantCulture);
			string fix = l.PrecedingFixedNanos == 0L ? "" : Fmt(l.PrecedingFixedSeconds, 3);
			string chords = l.Chords.Count > 0 ? SanitizeCell(string.Join(" ", l.Chords)) : "";
			string comments = l.Comments.Count > 0 ? SanitizeCell(string.Join("; ", l.Comments)) : "";
			sb.Append(l.Id).Append('|')
				.Append(l.SourceLineNumber?.ToString(CultureInfo.InvariantCulture) ?? "").Append('|')
				.Append(l.BeatCount).Append('|')
				.Append(adv).Append('|')
				.Append(l.Bpb).Append('|')
				.Append(Fmt(l.AuthoredBpm, 2)).Append('|')
				.Append(Fmt(t.EffectiveBpm, 2)).Append('|')
				.Append(Fmt(t.StartSeconds, 3)).Append('|')
				.Append(Fmt(t.EndSeconds, 3)).Append('|')
				.Append(fix).Append('|')
				.Append(flags).Append('|')
				.Append(SanitizeCell(l.LyricText)).Append('|')
				.Append(chords).Append('|')
				.AppendLine(comments);
		}
		sb.Append("</untrusted_song_text>");
		return sb.ToString();
	}

	/// <summary>Compact pipe-delimited table of per-line drift statistics wrapped in a single untrusted fence.</summary>
	private static string FormatDriftTable(List<LineDriftSummary> lines)
	{
		var sb = new StringBuilder();
		sb.AppendLine("<untrusted_song_text>");
		sb.AppendLine("id|src|beats|bpm|start|end|medMs|maxMs|signedMs|lyric");
		foreach (var l in lines)
			sb.Append(l.LineId).Append('|')
				.Append(l.SourceLineNumber?.ToString(CultureInfo.InvariantCulture) ?? "").Append('|')
				.Append(l.BeatCount).Append('|')
				.Append(Fmt(l.EffectiveBpm, 2)).Append('|')
				.Append(Fmt(l.StartSeconds, 3)).Append('|')
				.Append(Fmt(l.EndSeconds, 3)).Append('|')
				.Append(Fmt(l.MedianPhaseErrMs, 1)).Append('|')
				.Append(Fmt(l.MaxPhaseErrMs, 1)).Append('|')
				.Append(Fmt(l.SignedMeanOffsetMs, 1)).Append('|')
				.AppendLine(SanitizeCell(l.LyricPreview));
		sb.Append("</untrusted_song_text>");
		return sb.ToString();
	}

	/// <summary>
	/// Declares JSON Schema definitions for all tools.
	/// CCDV-F best practice: keep tool descriptions crisp, state defaults/units/sign conventions
	/// right in the schema, and use strict JSON types (<c>enum</c>, <c>minItems</c>, <c>required</c>)
	/// so Claude generates valid arguments on the first attempt.
	/// </summary>
	private List<ToolDefinition> BuildDefinitions()
	{
		var tools = new List<ToolDefinition>();

		if (_allowLoadTool)
			tools.Add(new ToolDefinition(
				"load_song_request",
				"Load a BeatPrompter .sync-request.json file dumped by TestAutoSyncCorpus so the other sync tools can inspect and evaluate it.",
				new JsonObject
				{
					["type"] = "object",
					["properties"] = new JsonObject
					{
						["path"] = new JsonObject
						{
							["type"] = "string",
							["description"] = "Absolute or relative file path to a .sync-request.json file."
						}
					},
					["required"] = new JsonArray("path")
				}
			));

		tools.Add(new ToolDefinition(
			"get_song_overview",
			"Returns compact song metadata, segment durations, authored vs DSP-baseline evaluations (medMs/p90Ms/maxMs, overshootSec, leftoverSec, worstLines pipe-table), and linesTable (pipe-delimited: id|src|beats|adv|bpb|auth|base|start|end|fix|flags|lyric|chords|comments; blank adv=beats, blank fix=0, flags: C=chorus, B=inline bpm tag).",
			new JsonObject
			{
				["type"] = "object",
				["properties"] = new JsonObject
				{
					["includeAllLines"] = new JsonObject
					{
						["type"] = "boolean",
						["description"] = "Whether to include the per-line table (default true)."
					}
				}
			}
		));

		tools.Add(new ToolDefinition(
			"inspect_audio_window",
			"Inspects pre-detected default spectral-flux onsets inside [startSeconds, endSeconds] for a segment: onset density, median inter-onset interval (IOI), implied IOI BPM, quiet gaps >= 0.6s, and strongest onsets.",
			new JsonObject
			{
				["type"] = "object",
				["properties"] = new JsonObject
				{
					["segmentIndex"] = new JsonObject { ["type"] = "integer", ["description"] = "Segment index (usually 0)." },
					["startSeconds"] = new JsonObject { ["type"] = "number", ["description"] = "Window start time in seconds." },
					["endSeconds"] = new JsonObject { ["type"] = "number", ["description"] = "Window end time in seconds." }
				},
				["required"] = new JsonArray("segmentIndex", "startSeconds", "endSeconds")
			}
		));

		tools.Add(new ToolDefinition(
			"inspect_wav_window",
			"Reads the raw WAV audio directly for [startSeconds, endSeconds] (max 60s) and runs window-locally-normalized, high-sensitivity spectral-flux onset detection plus an RMS dB energy profile and local tempo fit. Use this whenever inspect_audio_window shows sparse or zero onsets (e.g. quiet piano/acoustic intros, breakdowns, or soft endings that fell below the whole-song onset threshold).",
			new JsonObject
			{
				["type"] = "object",
				["properties"] = new JsonObject
				{
					["segmentIndex"] = new JsonObject { ["type"] = "integer", ["description"] = "Segment index (usually 0)." },
					["startSeconds"] = new JsonObject { ["type"] = "number", ["description"] = "Window start time in seconds." },
					["endSeconds"] = new JsonObject { ["type"] = "number", ["description"] = "Window end time in seconds (max 60s span)." },
					["minBpm"] = new JsonObject { ["type"] = "number", ["description"] = "Min BPM for local tempo fit on sensitive onsets (default 55)." },
					["maxBpm"] = new JsonObject { ["type"] = "number", ["description"] = "Max BPM for local tempo fit on sensitive onsets (default 190)." },
					["minRelativeStrength"] = new JsonObject { ["type"] = "number", ["description"] = "Window-local flux threshold fraction 0.005..0.5 (default 0.03)." },
					["localMeanRatio"] = new JsonObject { ["type"] = "number", ["description"] = "Local peak-to-mean flux ratio 1.05..3.0 (default 1.20)." },
					["noiseFloorDb"] = new JsonObject { ["type"] = "number", ["description"] = "Silence floor in dBFS (default -55)." },
					["maxOnsets"] = new JsonObject { ["type"] = "integer", ["description"] = "Max onsets to return (default 50, max 120)." }
				},
				["required"] = new JsonArray("segmentIndex", "startSeconds", "endSeconds")
			}
		));

		tools.Add(new ToolDefinition(
			"fit_local_tempo",
			"Searches candidate BPMs within [minBpm, maxBpm] over audio onsets in [startSeconds, endSeconds] using harmonic phase coherence. Useful when the true local tempo falls outside DSP's +/-15% search window or shifts abruptly. Pass sensitiveWavWindow to fit against high-sensitivity WAV onsets inside quiet passages.",
			new JsonObject
			{
				["type"] = "object",
				["properties"] = new JsonObject
				{
					["segmentIndex"] = new JsonObject { ["type"] = "integer", ["description"] = "Segment index (usually 0)." },
					["startSeconds"] = new JsonObject { ["type"] = "number", ["description"] = "Window start time in seconds." },
					["endSeconds"] = new JsonObject { ["type"] = "number", ["description"] = "Window end time in seconds." },
					["minBpm"] = new JsonObject { ["type"] = "number", ["description"] = "Minimum BPM to search (e.g. 60)." },
					["maxBpm"] = new JsonObject { ["type"] = "number", ["description"] = "Maximum BPM to search (e.g. 180)." },
					["topK"] = new JsonObject { ["type"] = "integer", ["description"] = "Number of top tempo peaks to return (default 5, max 15)." },
					["sensitiveWavWindow"] = new JsonObject
					{
						["type"] = "array",
						["description"] = "Optional [startSeconds, endSeconds] quiet window (max 60s) to fit using sensitive WAV onsets instead of the empty/sparse default onset list.",
						["items"] = new JsonObject { ["type"] = "number" },
						["minItems"] = 2,
						["maxItems"] = 2
					}
				},
				["required"] = new JsonArray("segmentIndex", "startSeconds", "endSeconds", "minBpm", "maxBpm")
			}
		));

		tools.Add(new ToolDefinition(
			"evaluate_bpm_plan",
			"Simulates BeatPrompter's exact nanosecond timeline for a proposed BPM plan on a segment. Returns median/p90/max phase error (ms), signed mean offset per line (positive = audio onset is AFTER predicted beat so BPM is too fast; negative = BPM is too slow), overshoot, leftover, BPM change count, and worst lines.",
			new JsonObject
			{
				["type"] = "object",
				["properties"] = new JsonObject
				{
					["segmentIndex"] = new JsonObject { ["type"] = "integer", ["description"] = "Segment index (usually 0)." },
					["base"] = new JsonObject
					{
						["type"] = "string",
						["enum"] = new JsonArray("baseline", "authored"),
						["description"] = "Starting map before applying bpmByLineId overrides (default 'baseline')."
					},
					["bpmByLineId"] = new JsonObject
					{
						["type"] = "object",
						["description"] = "Sparse or complete map of string line ID (e.g. \"12\") -> BPM number.",
						["additionalProperties"] = new JsonObject { ["type"] = "number" }
					},
					["startLineId"] = new JsonObject { ["type"] = "integer", ["description"] = "Optional first line ID to include in lineRange." },
					["endLineId"] = new JsonObject { ["type"] = "integer", ["description"] = "Optional last line ID to include in lineRange." },
					["worstCount"] = new JsonObject { ["type"] = "integer", ["description"] = "Number of worst-drift lines to return (default 10)." },
					["sensitiveWavWindow"] = new JsonObject
					{
						["type"] = "array",
						["description"] = "Optional [startSeconds, endSeconds] quiet window (max 60s) to grade using sensitive WAV onsets instead of the empty/sparse default onset list.",
						["items"] = new JsonObject { ["type"] = "number" },
						["minItems"] = 2,
						["maxItems"] = 2
					}
				},
				["required"] = new JsonArray("segmentIndex")
			}
		));

		tools.Add(new ToolDefinition(
			"submit_bpm_plan",
			"Validates and submits the final BPM plan for BeatPrompter to apply. Call this once you are satisfied with your plan (or if the baseline is already optimal). Any omitted line IDs inherit from 'base' ('baseline' or 'authored').",
			new JsonObject
			{
				["type"] = "object",
				["properties"] = new JsonObject
				{
					["base"] = new JsonObject
					{
						["type"] = "string",
						["enum"] = new JsonArray("baseline", "authored"),
						["description"] = "Base map for omitted line IDs (default 'baseline')."
					},
					["bpmByLineId"] = new JsonObject
					{
						["type"] = "object",
						["description"] = "Map of string line ID -> final BPM (20.0 to 320.0). Can be sparse overrides on top of 'base'.",
						["additionalProperties"] = new JsonObject { ["type"] = "number" }
					},
					["allowLargeTempoJumps"] = new JsonObject
					{
						["type"] = "boolean",
						["description"] = "Opt-in override (default false) required only when submitting an unauthored >25% single-line BPM jump for a genuinely verified tempo/feel shift."
					},
					["warnings"] = new JsonObject
					{
						["type"] = "array",
						["description"] = "Optional warnings if the audio/song structure has an unresolvable mismatch.",
						["items"] = new JsonObject
						{
							["type"] = "object",
							["properties"] = new JsonObject
							{
								["lineNumber"] = new JsonObject { ["type"] = "integer" },
								["message"] = new JsonObject { ["type"] = "string" }
							},
							["required"] = new JsonArray("lineNumber", "message")
						}
					}
				}
			}
		));

		return tools;
	}
}
