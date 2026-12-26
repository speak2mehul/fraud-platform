# Week 1: model comparison and cost per explanation

Fill this in during week 1. The cost section feeds ADR 3. Use each provider's current list prices on the day you write it, and note that date.

## Candidates

Pick three: for example one frontier hosted model, one open-weight model you could run privately, and one small model for routing.

| Axis | Model 1 | Model 2 | Model 3 |
|---|---|---|---|
| Quality on our cases (first impression until the week 10 golden set) | | | |
| Latency: time to first token, total for a 300-token answer | | | |
| Cost per explanation call (see below) | | | |
| Context window | | | |
| Deployment: where the data goes, can it run in India or on-premises | | | |

**Choice for development:** ...
**Choice for hard cases:** ...

## Cost of one explanation call

Shape from the plan: 1,500-token system prompt + 500 tokens of transaction data + 2,000 tokens of retrieved typology notes = 4,000 input tokens; 300 output tokens.

Prices checked on: YYYY-MM-DD

| | Model 1 | Model 2 | Model 3 |
|---|---|---|---|
| Input price per million tokens | | | |
| Output price per million tokens | | | |
| Cost per call = 4,000 x input + 300 x output | | | |
| With prompt caching on the fixed system prompt | | | |
| Blended, if 70% of cases go to the cheapest model | | | |
| Monthly at N explained cases a day | | | |
