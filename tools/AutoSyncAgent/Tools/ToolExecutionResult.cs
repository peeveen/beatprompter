using BeatPrompter.AutoSyncAgent.Models;

namespace BeatPrompter.AutoSyncAgent.Tools;

/// <summary>
/// Outcome of executing a single tool call in <see cref="SyncToolbox"/>.
/// </summary>
/// <param name="Content">Compact JSON or text payload returned verbatim to Claude / MCP client.</param>
/// <param name="IsError">Signals a tool-level error (<c>is_error: true</c>) so the model can inspect and retry.</param>
/// <param name="FinalSubmission">
/// Non-null only when <c>submit_bpm_plan</c> succeeds; causes <see cref="Agent.ClaudeAgentLoop"/> to exit
/// immediately and return this validated response to BeatPrompter.
/// </param>
public sealed record ToolExecutionResult(
	string Content,
	bool IsError = false,
	AutoSyncResponse? FinalSubmission = null
);
