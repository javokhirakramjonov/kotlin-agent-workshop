# Step 2 — Terminal chat that keeps history

## The idea
The program now owns a `messages` list that survives across turns — that list
*is* the conversation's memory. Each loop iteration appends the user's line,
sends the **whole list**, then appends the reply so it's present next time.
Because we re-send everything, the stateless model appears to "remember." (We
also add one line to `build.gradle.kts` so the program can read the terminal.)

## Run it
```
./gradlew -q --console=plain run
```
Try: tell it your name, then in a *separate* line ask what your name is. It
answers correctly only because Step 2 re-sent the history.

## Check question
We re-send the *entire* history on every call, and the list only grows. What
problem does this create as the conversation gets long, and what specific
resource puts a hard ceiling on how much history we can send?

> Answer: the **context window** (measured in **tokens**) is the hard ceiling;
> cost and latency also grow with every token. Real agents eventually trim or
> summarize old history.
