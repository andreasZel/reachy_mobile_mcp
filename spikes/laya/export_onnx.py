"""Export laya-multilingual to ONNX (fp32) and quantize it to int8 (dynamic, per-tensor, 7-bit weights)."""
import argparse
import os
import time
from pathlib import Path

import torch

import laya
import laya.common as common

INPUTS = ["input_ids", "attention_mask", "marker_pos", "marker_mask", "qtype"]
OUTPUTS = ["logits", "act_logits"]


class Wrapper(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, input_ids, attention_mask, marker_pos, marker_mask, qtype):
        return self.model(input_ids, attention_mask, marker_pos, marker_mask, qtype)


def export(model, path, opset):
    # The CPU window/head fast paths branch on Python values; trace the plain path
    common._can_use_cpu_windows = lambda *a, **k: False
    common._can_use_cpu_head = lambda *a, **k: False
    torch.backends.mha.set_fastpath_enabled(False)

    n, length, k = 2, 48, 3
    sample = (torch.randint(5, 1000, (n, length)), torch.ones(n, length, dtype=torch.long), torch.tensor([[10, 20, 30], [11, 21, 0]]), torch.tensor([[True, True, True], [True, True, False]]), torch.tensor([0, 0]))
    sample[1][1, 40:] = 0

    dyn = {"input_ids": {0: "rows", 1: "len"}, "attention_mask": {0: "rows", 1: "len"}, "marker_pos": {0: "rows", 1: "k"}, "marker_mask": {0: "rows", 1: "k"}, "qtype": {0: "rows"}, "logits": {0: "rows", 1: "k"}, "act_logits": {0: "rows"}}
    torch.onnx.export(Wrapper(model).eval(), sample, path, input_names=INPUTS, output_names=OUTPUTS, dynamic_axes=dyn, opset_version=opset, dynamo=False, external_data=False)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="convaiinnovations/laya-multilingual")
    parser.add_argument("--out-dir", default=str(Path(__file__).with_name("onnx")))
    parser.add_argument("--opset", type=int, default=17)
    parser.add_argument("--skip-export", action="store_true", help="reuse onnx/laya.onnx")
    parser.add_argument("--ops", default="MatMul,Gemm,Gather")
    parser.add_argument("--exclude", default="", help="comma-separated node name substrings to keep fp32")
    parser.add_argument("--per-channel", action="store_true", help="breaks the model: every answer ~uniform")
    parser.add_argument("--full-range", action="store_true", help="8-bit weights; 2 confident misses on x86")
    parser.add_argument("--name", default="laya-int8")
    args = parser.parse_args()

    out = Path(args.out_dir)
    out.mkdir(exist_ok=True)
    fp32, int8 = out / "laya.onnx", out / f"{args.name}.onnx"

    if not args.skip_export:
        agent = laya.Agent(args.model, device="cpu")
        model = agent.model.float().eval()
        model.encoder.config._attn_implementation = "eager"
        print("params", sum(p.numel() for p in model.parameters()) / 1e6, "M")

        t = time.perf_counter()
        with torch.no_grad():
            export(model, str(fp32), args.opset)
        print(f"fp32 export {time.perf_counter() - t:.0f} s, {os.path.getsize(fp32) / 2**20:.0f} MB")

    import onnx
    from onnxruntime.quantization import QuantType, quantize_dynamic
    from onnxruntime.quantization.shape_inference import quant_pre_process

    pre = out / "laya-pre.onnx"
    if not (args.skip_export and pre.exists()):
        quant_pre_process(str(fp32), str(pre), skip_symbolic_shape=True)
    ops = args.ops.split(",")
    patterns = [p for p in args.exclude.split(",") if p]
    graph = onnx.load(str(pre), load_external_data=False).graph
    excluded = [n.name for n in graph.node if n.op_type in ops and any(p in n.name for p in patterns)]
    print(f"quantizing {ops}, {len(excluded)} nodes kept fp32")
    quantize_dynamic(str(pre), str(int8), weight_type=QuantType.QInt8, op_types_to_quantize=ops, nodes_to_exclude=excluded, per_channel=args.per_channel, reduce_range=not args.full_range)
    drop_unused_opsets(int8)
    print(f"{int8.name} {os.path.getsize(int8) / 2**20:.0f} MB")


def drop_unused_opsets(path):
    """The quantizer stamps preview domains (ai.onnx.ml 5) that older runtimes refuse; keep only used ones."""
    import onnx
    model = onnx.load(str(path))
    used = {n.domain for n in model.graph.node} | {""}
    kept = [o for o in model.opset_import if o.domain in used]
    if len(kept) < len(model.opset_import):
        del model.opset_import[:]
        model.opset_import.extend(kept)
        onnx.save(model, str(path))


if __name__ == "__main__":
    main()
