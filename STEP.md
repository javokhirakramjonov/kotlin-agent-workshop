# Step 4 — The agent loop

## The idea
This loop turns "a model that can request tools" into an actual agent: call the
model → if it asked for tools, run them and append each result as a `tool`
message → call the model *again* with those results in history → repeat until it
replies with plain text. We cap it at **10 rounds** so a confused model can't
spin forever. The key idea: **the model is the planner** — we never decide when
it's done, we just keep looping until it stops asking for tools.

## Run it
```
./gradlew -q --console=plain run
```
Try: "How many sales were there between 2024-01-01 and 2024-01-31?" — it now
runs the tool and answers "42" in a sentence.

## Workshop note (a great bug to show)
A tempting mistake is `reply["tools_calls"]` (extra "s"). With dynamic JSON a
wrong key is **not** a compile error — it returns `null` silently, so the loop
"finishes" immediately and the tool is never called, while looking like it
works. Correct key: `reply["tool_calls"]`.

## Check question
After we run `count_sales` and get `42`, why call the model a *second* time
instead of just printing `42` ourselves?

> Answer: so the model can (a) decide whether more tool calls are needed and
> (b) compose the final natural-language answer. The model owns both decisions.
