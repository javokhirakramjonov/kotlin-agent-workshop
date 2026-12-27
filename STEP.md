# Step 7 — Replace built-in tools with a real MCP client

## The idea
Until now our tools lived *inside* this program. MCP moves them into a
**separate server process**. We launch the server, speak JSON-RPC over stdio
(`initialize` → `tools/list` → `tools/call`), convert its tool list into
Ollama's format, and feed it to the model exactly where our hardcoded `tools`
used to go. **The agent loop and `safeTool` do not change at all** — only the
*source* of the tools changes.

## The big lesson
From the model's point of view, nothing changed between Step 6 and Step 7: it
still just sees a list of tools and emits `tool_calls`. It can't tell whether a
tool is a local function or another process. That decoupling — a fixed, simple
tool interface — is the whole point of MCP: swap any MCP server in with zero
changes to the agent.

## Run it
This step needs the MCP server's installed binary. Build it once (in the
mcp-scratch project), then run the agent:
```
# in ~/code/mcp-scratch
./gradlew installDist

# in this project
./gradlew -q --console=plain run
```
Try: "What is 999999999 plus 888888888? Use the add tool." and "List the files
in the main folder." (tools `add` and `list_files` come from the server).

> The launch path is `~/code/mcp-scratch/build/install/mcp-scratch/bin/mcp-scratch`
> — edit `main()` if your server lives elsewhere.

## Check question
From the *model's* point of view, what changed between Step 6 and Step 7?

> Answer: nothing. It still receives a tool list and emits `tool_calls`. Only
> *we* changed where tools come from and how we run them.
