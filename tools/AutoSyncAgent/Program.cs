using System.Text;
using System.Text.Json;
using BeatPrompter.AutoSyncAgent.Agent;
using BeatPrompter.AutoSyncAgent.Mcp;
using BeatPrompter.AutoSyncAgent.Models;
using BeatPrompter.AutoSyncAgent.Tools;

// ============================================================================
// BeatPrompter TempoMatcher (.NET 10 CLI Entry Point)
// ============================================================================
// This single binary supports three subcommands over clean stdin/stdout streams:
//   1. "passthrough" -> Zero-LLM smoke test that returns BeatPrompter's DSP baseline verbatim.
//                       Used by Kotlin's TestProcessAutoSyncMatcher to verify the JSON IPC bridge.
//   2. "sync"        -> Runs ClaudeAgentLoop against Anthropic's Messages API for one song request,
//                       printing ONLY the final AutoSyncResponse JSON to stdout (logs go to stderr).
//   3. "mcp"         -> Runs a JSON-RPC 2.0 MCP server over stdio so Claude Code (or any MCP client)
//                       can call the exact same SyncToolbox tools interactively for dev/debugging.
//
// Note on AssemblyName: AutoSyncAgent.csproj builds this as TempoMatcher.dll/.exe to avoid
// Windows 11 Smart App Control heuristics that flag unsigned binaries with "Agent" in their name.
// ============================================================================

// Force UTF-8 on stdio so international song titles/lyrics don't get mangled by Windows code pages (CP1252).
Console.InputEncoding = Encoding.UTF8;
Console.OutputEncoding = Encoding.UTF8;

// Match Kotlin's ProcessAutoSyncMatcher JSON naming (camelCase, case-insensitive on read).
var jsonOptions = new JsonSerializerOptions
{
	PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
	PropertyNameCaseInsensitive = true
};

if (args.Length == 0 || args[0] is "-h" or "--help")
{
	PrintUsage();
	return 0;
}

string command = args[0].ToLowerInvariant();
string? inputPath = GetArgValue(args, "--input");

try
{
	return command switch
	{
		"passthrough" => RunPassthrough(inputPath, jsonOptions),
		"sync" => await RunSyncAsync(args, inputPath, jsonOptions),
		"mcp" => await RunMcpAsync(inputPath, jsonOptions),
		_ => InvalidCommand(command)
	};
}
catch (Exception ex)
{
	// Always write diagnostics to stderr so stdout never contains non-JSON garbage.
	Console.Error.WriteLine($"Error: {ex.Message}");
	return 1;
}

/// <summary>
/// Deterministic no-API subcommand: echoes BeatPrompter's own DSP baseline BPMs back as a valid
/// <see cref="AutoSyncResponse"/>. Useful for CI/unit testing the Kotlin <-> C# subprocess bridge.
/// </summary>
static int RunPassthrough(string? inputPath, JsonSerializerOptions jsonOptions)
{
	var request = ReadRequest(inputPath, jsonOptions);
	var bpmByLineId = new Dictionary<int, double>();
	var syncedSegments = new HashSet<int>();

	foreach (var seg in request.Segments)
	{
		if (seg.Onsets.Count == 0)
			continue;
		syncedSegments.Add(seg.SegmentIndex);
		foreach (var (id, bpm) in SyncToolbox.BuildBaselineMap(seg))
			bpmByLineId[id] = bpm;
	}

	var response = new AutoSyncResponse(bpmByLineId, syncedSegments, []);
	Console.Out.WriteLine(JsonSerializer.Serialize(response, jsonOptions));
	return 0;
}

/// <summary>
/// Runs the live Anthropic Messages API agent loop for one <see cref="AutoSyncRequest"/>
/// read from <c>--input</c> or stdin, writing the validated <see cref="AutoSyncResponse"/> JSON to stdout.
/// </summary>
static async Task<int> RunSyncAsync(string[] args, string? inputPath, JsonSerializerOptions jsonOptions)
{
	// Read API key exclusively from the environment (never pass secrets via CLI flags where process lists expose them).
	string? apiKey = Environment.GetEnvironmentVariable("ANTHROPIC_API_KEY");
	if (string.IsNullOrWhiteSpace(apiKey))
		throw new InvalidOperationException("ANTHROPIC_API_KEY environment variable is not set.");

	var request = ReadRequest(inputPath, jsonOptions);
	// Precedence: --model flag > AUTOSYNC_CLAUDE_MODEL env var > current Sonnet default.
	string model = GetArgValue(args, "--model") ?? Environment.GetEnvironmentVariable("AUTOSYNC_CLAUDE_MODEL") ?? "claude-sonnet-5-5";
	int maxTurns = int.TryParse(GetArgValue(args, "--max-turns"), out int mt) ? mt : 15;
	int maxTokens = int.TryParse(GetArgValue(args, "--max-tokens"), out int mtok) ? mtok : 4096;
	string? tracePath = GetArgValue(args, "--trace");
	bool fromAuthored = args.Contains("--from-authored", StringComparer.OrdinalIgnoreCase);

	var options = new ClaudeAgentOptions(
		ApiKey: apiKey,
		Model: model,
		MaxTurns: maxTurns,
		MaxTokens: maxTokens,
		StartFromBaseline: !fromAuthored,
		TracePath: tracePath
	);
	var loop = new ClaudeAgentLoop(options);
	var response = await loop.RunAsync(request);
	Console.Out.WriteLine(JsonSerializer.Serialize(response, jsonOptions));
	return 0;
}

/// <summary>
/// Starts the JSON-RPC 2.0 MCP stdio server exposing <see cref="SyncToolbox"/> (plus <c>load_song_request</c>)
/// for interactive tool inspection in Claude Code or any MCP-compatible host.
/// </summary>
static async Task<int> RunMcpAsync(string? inputPath, JsonSerializerOptions jsonOptions)
{
	AutoSyncRequest? initial = string.IsNullOrWhiteSpace(inputPath) ? null : ReadRequest(inputPath, jsonOptions);
	var toolbox = new SyncToolbox(initial, allowLoadTool: true);
	var server = new McpStdioServer(toolbox);
	await server.RunAsync(Console.In, Console.Out);
	return 0;
}

/// <summary>Loads an <see cref="AutoSyncRequest"/> from a file path (--input) or piped stdin.</summary>
static AutoSyncRequest ReadRequest(string? inputPath, JsonSerializerOptions jsonOptions)
{
	string json = string.IsNullOrWhiteSpace(inputPath) ? Console.In.ReadToEnd() : File.ReadAllText(inputPath);
	if (string.IsNullOrWhiteSpace(json))
		throw new InvalidOperationException("Empty AutoSyncRequest JSON input.");
	return JsonSerializer.Deserialize<AutoSyncRequest>(json, jsonOptions)
		?? throw new InvalidOperationException("Failed to deserialize AutoSyncRequest JSON.");
}

/// <summary>Simple two-token flag parser (e.g. <c>--model claude-sonnet-5-5</c>).</summary>
static string? GetArgValue(string[] args, string flag)
{
	for (int i = 1; i < args.Length - 1; i++)
		if (args[i].Equals(flag, StringComparison.OrdinalIgnoreCase))
			return args[i + 1];
	return null;
}

static int InvalidCommand(string command)
{
	Console.Error.WriteLine($"Unknown subcommand '{command}'.");
	PrintUsage();
	return 2;
}

static void PrintUsage() => Console.Error.WriteLine("""
	BeatPrompter TempoMatcher (.NET 10)

	Usage:
	  dotnet TempoMatcher.dll passthrough [--input <request.json>]
	  dotnet TempoMatcher.dll sync [--input <request.json>] [--model <id>] [--max-turns <n>] [--max-tokens <n>] [--trace <file.trace.jsonl>] [--from-authored]
	  dotnet TempoMatcher.dll mcp [--input <request.json>]
	""");
