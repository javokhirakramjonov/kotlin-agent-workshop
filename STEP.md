# Step 3 — One tool, and seeing what the model asks

## The idea
We give the model a **tool schema** (name, description, parameters as JSON
Schema) in a top-level `tools` array on every request. The model doesn't run
anything — when it decides the tool is needed, it replies with no text and
instead fills `message.tool_calls`, telling us *which* tool and *what*
arguments. Step 3 just prints that raw so you can see the request; actually
running it is Step 4.

## Run it
```
./gradlew -q --console=plain run
```
Try: "How many sales were there between 2024-01-01 and 2024-01-31?" — and watch
the raw `tool_calls` print.

## Tool-calling format (from Ollama's docs, not guessed)
- Request: `tools: [{ type:"function", function:{ name, description, parameters } }]`.
- Response: `message.tool_calls: [{ function:{ name, arguments } }]`, where
  `arguments` is a real JSON object.
- Note: this Ollama build also adds `id`/`index` fields the docs omit — always
  print the real output, don't trust the docs blindly.

## Check question
To actually run the tool, which two pieces must we read out of the `tool_calls`
JSON — and once we have the result, what `role` do we use to send it back?

> Answer: `function.name` and `function.arguments`; send the result as a message
> with `role: "tool"` (plus `content` and `tool_name`).
