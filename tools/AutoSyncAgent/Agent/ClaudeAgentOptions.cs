namespace BeatPrompter.AutoSyncAgent.Agent;

/// <summary>
/// Configuration for <see cref="ClaudeAgentLoop"/> covering model selection, token/turn budgets,
/// observability, and retry policy.
/// </summary>
/// <param name="ApiKey">Anthropic API key (read from <c>ANTHROPIC_API_KEY</c>).</param>
/// <param name="Model">Claude model ID (default <c>claude-sonnet-5-5</c>).</param>
/// <param name="MaxTurns">Circuit-breaker limit on agentic turns before aborting to bound latency and cost.</param>
/// <param name="MaxTokens">Maximum output tokens (including thinking tokens) per assistant turn.</param>
/// <param name="Temperature">
/// Optional sampling temperature. Left <c>null</c> by default so it is omitted from the request payload
/// (newer Claude models reject deprecated <c>temperature</c> parameters with HTTP 400).
/// </param>
/// <param name="StartFromBaseline">
/// Tells the agent whether its default starting BPM map is BeatPrompter's DSP baseline (<c>true</c>)
/// or the song's original authored BPMs (<c>false</c>, via <c>--from-authored</c>).
/// </param>
/// <param name="TracePath">Optional output path for per-turn JSONL trace events (usage, tool calls, cache stats).</param>
/// <param name="EndpointUrl">Anthropic Messages API endpoint (overrideable for testing/proxies).</param>
/// <param name="MaxRetries">Maximum retry attempts on transient 429/5xx/529 HTTP responses.</param>
public sealed record ClaudeAgentOptions(
	string ApiKey,
	string Model = "claude-sonnet-5-5",
	int MaxTurns = 15,
	int MaxTokens = 4096,
	double? Temperature = null,
	bool StartFromBaseline = true,
	string? TracePath = null,
	string EndpointUrl = "https://api.anthropic.com/v1/messages",
	int MaxRetries = 4
);
