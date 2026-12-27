# Step 5 — Second tool, multi-call reasoning

## The idea
With two tools and today's date in a system message, the model can plan a
multi-step investigation on its own. We don't tell it *how* to answer "why did
sales drop" — it decides to pull both months' totals and both months' category
breakdowns, compare them, and find the cause. Each loop round may contain
several tool calls; our loop runs them all and feeds every result back. We also
print each tool call so you can *see* the chain.

## Run it
```
./gradlew -q --console=plain run
```
Try: "Why did sales drop last month compared to the month before?" — watch it
call `count_sales` and `sales_by_category` several times, then explain that
gadgets collapsed.

## Why the date matters
Remove the system-message date and the model can't resolve "last month." We
hand it `Today's date is <today>` so it maps words to real `YYYY-MM` values.

## Check question
Our loop trusts the model's tool calls completely. Name one thing the model
could send that would make the *current* code crash instead of recovering.

> Answer: e.g. omitting `end_date` — `args["end_date"]!!` throws a
> NullPointerException. A wrong tool name is already handled by the `else`, but
> bad arguments hit the `!!`. (Step 6 fixes this.)
