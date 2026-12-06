# Laya spike (#5)

PC baseline: `convaiinnovations/laya-multilingual` routes the commands in `commands.csv` (Greek + English, 3 tools) with one `choice` question.

```
py -3.12 -m venv .venv
.venv\Scripts\pip install -r requirements.txt
.venv\Scripts\python baseline.py --threshold 0.8 --out results.json
```

The first run downloads the model (~650 MB) to the Hugging Face cache. Answers with `answer_confidence` below `--threshold` count as `review` (the encoder models return no `route`).

ONNX export + int8 (writes `onnx/laya.onnx` fp32 1.2 GB and `onnx/laya-int8.onnx` 308 MB, git-ignored):

```
.venv\Scripts\pip install onnx onnxruntime onnxscript
.venv\Scripts\python export_onnx.py
.venv\Scripts\python baseline.py --onnx onnx\laya-int8.onnx
```

`--skip-export` reuses `onnx/laya.onnx` and the cached pre-processed graph `onnx/laya-pre.onnx`. In Git Bash set `MSYS_NO_PATHCONV=1` before passing `--exclude /model/...`.

| graph | size | acc el / en / all | gated >= 0.8 | RSS | median |
|---|---|---|---|---|---|
| torch fp32 | 644 MB file | 0.86 / 0.79 / 0.82 | 32, all correct | 1607 MB | 259 ms |
| ONNX fp32 | 1229 MB | 0.86 / 0.79 / 0.82 | 32, all correct | 1559 MB | 175 ms |
| int8, embeddings only | 666 MB | 0.86 / 0.79 / 0.82 | 33, all correct | 994 MB | 165 ms |
| int8 per-channel (any exclusions) | 309-351 MB | ~0.25 (uniform) | 0 | 655 MB | 165 ms |
| int8 per-tensor, 8-bit weights | 308 MB | 0.82 / 0.82 / 0.82 | 23, 2 wrong | 656 MB | 171 ms |
| **int8 per-tensor, 7-bit weights (default)** | **308 MB** | **0.71 / 0.89 / 0.80** | **20, all correct (0.7: 28, all correct)** | **650 MB** | **175 ms** |

`export_onnx.py` drops opset imports no node uses after quantizing (the quantizer stamps `ai.onnx.ml` 5 and preview domains, which older runtimes refuse).

Reference for the Kotlin `LayaRouter` (#14): `golden.py` writes `app/src/test/resources/laya/golden.json` with the exact `input_ids` / marker positions laya builds for every command in `commands.csv` and `evaluation/routing.csv`, plus int8 and fp32 probabilities. Rerun it after changing the question, the sets or the model:

```
.venv\Scripts\python golden.py
```
