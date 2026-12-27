# Step 1 — Send one message, print the answer

## The idea
A chat call to a local LLM is just one HTTP POST of JSON to Ollama's
`/api/chat`: a model name, a `messages` list, and `"stream": false` so we get
the whole reply in one response. Ollama replies with JSON whose
`message.content` holds the assistant's text. That single round-trip — build
JSON, POST, read `message.content` — is the one primitive every later step is
built on.

## Run it
```
./gradlew -q run
```
(Needs Ollama running with `gpt-oss:20b` pulled.)

## Check question
`messages` is a *list*, even though we only send one message, and the model
keeps no memory between calls. Why is the API shaped as a list of messages
rather than a single text field — and what does that imply we must do in Step 2
to hold a real conversation?

> Answer: because *we* must re-send the growing conversation ourselves. The
> model is stateless; the `messages` list is the memory. Step 2 keeps that list
> and appends every user line and every reply.
