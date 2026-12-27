# Step 6 — Handle problems (never crash)

## The idea
A tool call is where the outside world (a probabilistic model + real code that
can fail) meets our program. If an exception or a hang escapes here, the whole
agent dies. So we wrap tool execution in one function that **always returns a
string**: on success, the result; on any failure, `"ERROR: ..."`. That error
string goes back to the model as the tool result, so it can read the failure and
recover on its next turn. Two broken tools (`flaky_tool`, `slow_tool`) are added
so you can see it work.

## Run it
```
./gradlew -q --console=plain run
```
Try: "Call the flaky_tool once" (it fails → error returned, no crash) and "Call
the slow_tool once" (it hangs → times out after 5s, no crash).

## How safeTool works
- Runs the tool on a **worker thread**, waits at most 5 seconds.
- A **thrown exception** is caught → `"ERROR: ..."`. The real cause is in
  `e.cause`, because `future.get()` wraps it.
- A **hang** can't be caught with try/catch (a frozen thread can't rescue
  itself) → the waiting thread times out and calls `future.cancel(true)`.

## Check question
Why can't a plain `try/catch` protect us from `slow_tool` — what's different
about a hang versus a thrown exception?

> Answer: an exception *delivers control* to your catch block; a hang means
> control never returns, so there's nothing to catch. An outside observer with
> its own clock (the timeout) must step in.
