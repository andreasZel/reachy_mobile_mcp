# Laya spike (#5)

PC baseline: `convaiinnovations/laya-multilingual` routes the commands in `commands.csv` (Greek + English, 3 tools) with one `choice` question.

```
py -3.12 -m venv .venv
.venv\Scripts\pip install -r requirements.txt
.venv\Scripts\python baseline.py --threshold 0.8 --out results.json
```

The first run downloads the model (~650 MB) to the Hugging Face cache. Answers with `answer_confidence` below `--threshold` count as `review` (the encoder models return no `route`).
