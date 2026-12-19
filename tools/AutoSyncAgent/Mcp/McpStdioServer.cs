using System.Text.Json;
using System.Text.Json.Nodes;
using BeatPrompter.AutoSyncAgent.Tools;

namespace BeatPrompter.AutoSyncAgent.Mcp;

/// <summary>
/// Minimal, zero-dependency Model Context Protocol (MCP) server over newline-delimited JSON-RPC 2.0 stdio.
///
/// CCDV-F concepts demonstrated:
///   - MCP lifecycle handshake (<c>initialize</c> -> <c>notifications/initialized</c> -> <c>tools/list</c> / <c>tools/call</c>).
///   - Exact JSON-RPC 2.0 notification rule: messages without an <c>id</c> (such as <c>notifications/initialized</c>)
///     MUST NOT receive a response on stdout.
///   - Tool-layer reuse: wraps the exact same <see cref="SyncToolbox"/> used by <see cref="Agent.ClaudeAgentLoop"/>,
///     only differing in wire framing (<c>inputSchema</c> camelCase in MCP vs <c>input_schema</c> snake_case in Messages API).
///   - Distinction between JSON-RPC protocol errors (top-level <c>error</c> object with standard codes -32700/-32601/-32602)
///     and tool execution errors (top-level <c>result</c> with <c>isError: true</c> so the LLM can read and recover).
/// </summary>
public sealed class McpStdioServer
{
	private const string ProtocolVersion = "2024-11-05";
	private const string ServerName = "beatprompter-autosync";
	private const string ServerVersion = "0.1.0";

	private readonly SyncToolbox _toolbox;

	public McpStdioServer(SyncToolbox toolbox) => _toolbox = toolbox;

	/// <summary>
	/// Reads one JSON-RPC message per line from <paramref name="input"/> and writes responses to <paramref name="output"/>
	/// until EOF (when the MCP client closes stdin) or cancellation.
	/// </summary>
	public async Task RunAsync(TextReader input, TextWriter output, CancellationToken ct = default)
	{
		while (!ct.IsCancellationRequested)
		{
			string? line = await input.ReadLineAsync(ct);
			if (line is null)
				break;
			if (string.IsNullOrWhiteSpace(line))
				continue;

			JsonObject? request;
			try
			{
				request = JsonNode.Parse(line)?.AsObject();
			}
			catch (Exception ex)
			{
				// -32700 is the standard JSON-RPC 2.0 Parse error code.
				await WriteResponseAsync(output, MakeError(null, -32700, $"Parse error: {ex.Message}"));
				continue;
			}
			if (request is null)
				continue;

			// DeepClone id because it may be a string or integer, and JsonNode cannot be re-parented directly.
			var idNode = request["id"]?.DeepClone();
			string method = request["method"]?.GetValue<string>() ?? "";
			var @params = request["params"] as JsonObject;

			// JSON-RPC 2.0 notifications (e.g. "notifications/initialized") omit "id" and must not receive a response.
			if (idNode is null)
				continue;

			var response = HandleRequest(idNode, method, @params);
			await WriteResponseAsync(output, response);
		}
	}

	/// <summary>Routes core MCP methods required for a tools-only server.</summary>
	private JsonObject HandleRequest(JsonNode id, string method, JsonObject? @params) => method switch
	{
		"initialize" => MakeResult(id, new JsonObject
		{
			["protocolVersion"] = ProtocolVersion,
			["capabilities"] = new JsonObject
			{
				// We advertise static tool definitions (listChanged = false).
				["tools"] = new JsonObject { ["listChanged"] = false }
			},
			["serverInfo"] = new JsonObject
			{
				["name"] = ServerName,
				["version"] = ServerVersion
			}
		}),
		"ping" => MakeResult(id, new JsonObject()),
		"tools/list" => HandleToolsList(id),
		"tools/call" => HandleToolsCall(id, @params),
		// -32601 = JSON-RPC Method not found.
		_ => MakeError(id, -32601, $"Method not found: {method}")
	};

	/// <summary>Returns the MCP tool catalog using camelCase <c>inputSchema</c> (MCP spec naming).</summary>
	private JsonObject HandleToolsList(JsonNode id)
	{
		var tools = new JsonArray();
		foreach (var def in _toolbox.Definitions)
			tools.Add(new JsonObject
			{
				["name"] = def.Name,
				["description"] = def.Description,
				["inputSchema"] = def.InputSchema.DeepClone()
			});
		return MakeResult(id, new JsonObject { ["tools"] = tools });
	}

	/// <summary>Executes a requested tool and wraps the result in MCP's <c>{ content: [...], isError }</c> envelope.</summary>
	private JsonObject HandleToolsCall(JsonNode id, JsonObject? @params)
	{
		string? name = @params?["name"]?.GetValue<string>();
		if (string.IsNullOrWhiteSpace(name))
			// -32602 = JSON-RPC Invalid params.
			return MakeError(id, -32602, "Missing tool name in tools/call.");

		var args = @params?["arguments"] as JsonObject;
		var result = _toolbox.Execute(name, args);

		// Tool-level failures are returned as result.isError = true (NOT a JSON-RPC error)
		// so the client LLM sees the error text and can fix its arguments on the next call.
		var content = new JsonArray
		{
			new JsonObject
			{
				["type"] = "text",
				["text"] = result.Content
			}
		};
		var payload = new JsonObject
		{
			["content"] = content,
			["isError"] = result.IsError
		};
		return MakeResult(id, payload);
	}

	private static JsonObject MakeResult(JsonNode id, JsonObject result) => new()
	{
		["jsonrpc"] = "2.0",
		["id"] = id,
		["result"] = result
	};

	private static JsonObject MakeError(JsonNode? id, int code, string message) => new()
	{
		["jsonrpc"] = "2.0",
		["id"] = id,
		["error"] = new JsonObject
		{
			["code"] = code,
			["message"] = message
		}
	};

	private static async Task WriteResponseAsync(TextWriter output, JsonObject response)
	{
		// Single-line compact JSON + immediate flush is mandatory for line-framed stdio MCP transports.
		await output.WriteLineAsync(response.ToJsonString());
		await output.FlushAsync();
	}
}
