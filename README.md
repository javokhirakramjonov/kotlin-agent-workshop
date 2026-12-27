# Kotlin AI Agent — from scratch (workshop)

Build a small AI agent in Kotlin, one idea at a time, with **no agent framework
and no MCP SDK** — only `kotlinx-serialization-json` and Java's `HttpClient`.
Model: `gpt-oss:20b` in [Ollama](https://ollama.com) at
`http://localhost:11434/api/chat`.

Each step is its own git branch and its own single commit, so you can show any
checkpoint and diff between them live.

## How to use this in a workshop

```bash
git checkout step-1      # the code as of that step
cat STEP.md              # the idea, how to run it, and a check question
./gradlew -q --console=plain run
```

To show exactly what a step *adds*:
```bash
git diff step-3 step-4   # what the agent loop added
git diff step-6 step-7   # what MCP changed (spoiler: the loop didn't)
```

## The steps

| Branch | Title | New idea |
|--------|-------|----------|
| `step-1` | Send one message | One HTTP POST → `message.content` |
| `step-2` | Keep history | The `messages` list is the memory; model is stateless |
| `step-3` | One tool | Send a tool schema; read raw `tool_calls` |
| `step-4` | The agent loop | Run tool → feed result back → repeat (max 10) |
| `step-5` | Second tool + date | One question drives several tool calls |
| `step-6` | Handle problems | `safeTool`: catch failures, time out hangs, never crash |
| `step-7` | MCP client | Tools move to a separate process over stdio |

The last branch (`step-7`) and `main` are the same.

## Requirements

- JDK 21 (configured via the Gradle toolchain; see `gradle.properties`).
- Ollama running, with the model pulled: `ollama pull gpt-oss:20b`.
- **Step 7 only:** a running MCP server. This repo launches the companion
  `mcp-scratch` server; build it first with `./gradlew installDist` in that
  project, and adjust the path in `src/main/kotlin/Main.kt` if needed.

## The whole arc in one line

One chat call → keep the history → offer a tool → loop until done → survive
failures → move the tools into their own process. That last move is all MCP
really is.

## Teaching tips

- Steps 4 and 6 are the best "you write it" exercises — the agent loop and the
  error handling. Let learners attempt them before revealing the code.
- `git diff step-6 step-7` is the punchline: the loop is untouched. The model
  never knew the tools moved out of the house.

---

Built with [Claude Code](https://claude.com/claude-code) as a guided,
step-by-step exercise.
