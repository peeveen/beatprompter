# BeatPrompter AutoSyncAgent (C# / .NET 10)

Experimental agentic auto-sync matcher for BeatPrompter's pluggable `AutoSyncMatcher` interface, built with zero external NuGet dependencies and designed to exercise Anthropic **Claude Certified Developer – Foundations (CCDV-F)** concepts in a real audio/timing domain.

## Modes

1. **`passthrough`** — Echoes the DSP baseline BPM map back as `AutoSyncResponse` JSON (no API key needed). Verifies the Kotlin ↔ C# `ProcessAutoSyncMatcher` wire contract.
2. **`sync`** — Runs a custom Claude Messages API tool-use agent loop (`ClaudeAgentLoop`) with prompt caching, retry/backoff on 429/529, prompt-injection fencing (`<untrusted_song_text>`), deterministic BPM/ID guardrails, token accounting, and optional JSONL trace logging.
3. **`mcp`** — Exposes the exact same `SyncToolbox` over JSON-RPC 2.0 stdio as an MCP server so you can drive it interactively from **Claude Code** (`.mcp.json`) or custom Skills.

## Quick Start

### 1. Build

```powershell
dotnet build tools/AutoSyncAgent/AutoSyncAgent.csproj
```

### 2. Dump a `.sync-request.json` from your corpus (and test `passthrough`)

```powershell
./gradlew :app:testDebugUnitTest --tests com.stevenfrew.beatprompter.TestAutoSyncCorpus `
  -PautoSyncCorpusDir=C:/Users/steve/repos/beatprompter-corpus-test/songs `
  -PautoSyncCorpusAudioDir=C:/Users/steve/repos/beatprompter-corpus-test/audio `
  -PautoSyncCorpusFragmentsDir=C:/Users/steve/repos/beatprompter-corpus-test/fragments `
  -PautoSyncCorpusMidiAliasesDir=C:/Users/steve/repos/beatprompter-corpus-test/midialiases `
  -PautoSyncCorpusFilter=IShouldHaveKnownBetter `
  -PautoSyncCorpusWriteOutput=true `
  -PautoSyncCorpusDumpRequests=true `
  -PautoSyncMatcherCommand="dotnet tools/AutoSyncAgent/bin/Debug/net10.0/TempoMatcher.dll passthrough" `
  --rerun-tasks
```

Dumped request JSON files are written to `app/build/reports/auto-sync-corpus/requests/`.

### 3. Run the Claude agent directly on a single dumped song

```powershell
$env:ANTHROPIC_API_KEY = "sk-ant-..."
dotnet tools/AutoSyncAgent/bin/Debug/net10.0/TempoMatcher.dll sync `
  --input app/build/reports/auto-sync-corpus/requests/<song>.sync-request.json `
  --model claude-sonnet-5-5 `
  --trace run.trace.jsonl
```

Or run it end-to-end inside `TestAutoSyncCorpus` (including round-trip BeatPrompter verification and corpus report scoring):

```powershell
$env:ANTHROPIC_API_KEY = "sk-ant-..."
./gradlew :app:testDebugUnitTest --tests com.stevenfrew.beatprompter.TestAutoSyncCorpus `
  -PautoSyncCorpusDir=C:/Users/steve/repos/beatprompter-corpus-test/songs `
  -PautoSyncCorpusAudioDir=C:/Users/steve/repos/beatprompter-corpus-test/audio `
  -PautoSyncCorpusFragmentsDir=C:/Users/steve/repos/beatprompter-corpus-test/fragments `
  -PautoSyncCorpusMidiAliasesDir=C:/Users/steve/repos/beatprompter-corpus-test/midialiases `
  -PautoSyncCorpusFilter=IShouldHaveKnownBetter `
  -PautoSyncCorpusWriteOutput=true `
  -PautoSyncMatcherCommand="dotnet tools/AutoSyncAgent/bin/Debug/net10.0/TempoMatcher.dll sync --trace autosync.trace.jsonl" `
  --rerun-tasks
```

### 4. Use as an MCP Server in Claude Code

Add a `.mcp.json` (git-ignored or local) pointing at `dotnet` + the compiled DLL (the assembly name is `TempoMatcher` to avoid Windows Smart App Control heuristics on `"Agent"`):

```json
{
  "mcpServers": {
    "beatprompter-autosync": {
      "command": "dotnet",
      "args": ["tools/AutoSyncAgent/bin/Debug/net10.0/TempoMatcher.dll", "mcp"]
    }
  }
}
```

Then in Claude Code, ask it to call `load_song_request` with any dumped `.sync-request.json` path and diagnose/fix tempo drift using `get_song_overview`, `inspect_audio_window`, `inspect_wav_window`, `fit_local_tempo`, `evaluate_bpm_plan`, and `submit_bpm_plan`.

## CCDV-F Concepts Exercised

| Exam Domain | Where It Lives |
|---|---|
| Custom agent loop & tool dispatch | `Agent/ClaudeAgentLoop.cs` |
| Tool schemas & structured validation | `Tools/SyncToolbox.cs` (`submit_bpm_plan` guardrails) |
| Prompt caching & token budgeting | `ClaudeAgentLoop.cs` (`ephemeral` breakpoints on system, tools, sliding user turn; sparse BPM overrides) |
| API error handling & retries | `ClaudeAgentLoop.cs` (`SendWithRetryAsync`, `Retry-After` + exponential backoff on 429/529) |
| Prompt-injection defense | `<untrusted_song_text>` fencing in `SyncToolbox.cs` + system prompt rules |
| Evals & trace analysis | `TestAutoSyncCorpus` round-trip/phase-error harness + `--trace <file.trace.jsonl>` |
| Custom MCP server | `Mcp/McpStdioServer.cs` (JSON-RPC 2.0 over stdio) |
