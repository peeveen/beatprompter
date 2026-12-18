using System.Text.Json.Nodes;

namespace BeatPrompter.AutoSyncAgent.Tools;

/// <summary>
/// Transport-agnostic schema descriptor for a single tool in <see cref="SyncToolbox"/>.
/// Serialized as <c>input_schema</c> for Anthropic's Messages API (<see cref="Agent.ClaudeAgentLoop"/>)
/// and as <c>inputSchema</c> for MCP's <c>tools/list</c> (<see cref="Mcp.McpStdioServer"/>).
/// </summary>
public sealed record ToolDefinition(
	string Name,
	string Description,
	JsonObject InputSchema
);
