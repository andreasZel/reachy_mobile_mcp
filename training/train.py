"""Fine-tunes HSEmotion B0 on the face crops, split by session, and reports before vs after."""
import argparse
import copy
import itertools
import json
import random
import time
from pathlib import Path

import numpy as np
import torch
from PIL import Image
from sklearn.metrics import confusion_matrix, f1_score, precision_recall_fscore_support
from torchvision import transforms

from common import AFFECTNET, AFFECTNET_TO_MOOD, DATA, MEAN, MOODS, ROOT, STD, IMG_SIZE, affectnet_to_mood, pretrained_model, read_crops, to_tensor

AUGMENT = transforms.Compose([transforms.RandomResizedCrop(IMG_SIZE, scale=(0.8, 1.0), ratio=(0.9, 1.1)), transforms.RandomHorizontalFlip(), transforms.RandomRotation(10), transforms.ColorJitter(0.3, 0.3, 0.2), transforms.ToTensor(), transforms.Normalize(MEAN, STD)])


def split_sessions(rows, test, val):
    sessions = sorted({r["session"] for r in rows})
    if not test or not val:
        if len(sessions) < 3:
            raise SystemExit(f"Need at least 3 sessions for train/val/test, found {sessions}")
        test = test or [sessions[-1]]
        val = val or [s for s in sessions if s not in test][-1:]
    unknown = [s for s in test + val if s not in sessions]
    if unknown or set(test) & set(val):
        raise SystemExit(f"Bad split: unknown {unknown}, overlap {sorted(set(test) & set(val))}, sessions {sessions}")
    train = [s for s in sessions if s not in test and s not in val]
    if not train:
        raise SystemExit("No sessions left for training")
    return {"train": train, "val": val, "test": test}


def load(rows):
    images = [Image.open(r["path"]).convert("RGB") for r in rows]
    return images, torch.tensor([r["label"] for r in rows])


@torch.no_grad()
def predict_moods(model, images, baseline, batch=64):
    model.eval()
    out = []
    for i in range(0, len(images), batch):
        logits = model(torch.stack([to_tensor(im) for im in images[i:i + batch]]))
        probs = logits.softmax(1)
        out.append(affectnet_to_mood(probs) if baseline else probs)
    return torch.cat(out)


def metrics(probs, labels):
    pred = probs.argmax(1).numpy()
    true = labels.numpy()
    precision, recall, f1, support = precision_recall_fscore_support(true, pred, labels=range(len(MOODS)), zero_division=0)
    return {
        "accuracy": float((pred == true).mean()),
        "macro_f1": float(f1_score(true, pred, labels=range(len(MOODS)), average="macro", zero_division=0)),
        "per_class": {m: {"precision": float(p), "recall": float(r), "f1": float(f), "support": int(s)} for m, p, r, f, s in zip(MOODS, precision, recall, f1, support)},
        "confusion": confusion_matrix(true, pred, labels=range(len(MOODS))).tolist(),
    }


def build(unfreeze, dropout):
    model = pretrained_model()
    head = model.classifier
    rows = {m: [i for i, a in enumerate(AFFECTNET) if AFFECTNET_TO_MOOD[a] == m] for m in MOODS}
    model.reset_classifier(len(MOODS))
    # warm start: each mood row is the mean of its AffectNet rows
    with torch.no_grad():
        model.classifier.weight.copy_(torch.stack([head.weight[rows[m]].mean(0) for m in MOODS]))
        model.classifier.bias.copy_(torch.stack([head.bias[rows[m]].mean(0) for m in MOODS]))
    model.drop_rate = dropout
    for p in model.parameters():
        p.requires_grad = False
    trainable = [model.classifier, model.conv_head, model.bn2] + list(model.blocks[len(model.blocks) - unfreeze:])
    for module in trainable:
        for p in module.parameters():
            p.requires_grad = True
    return model


def train_one(config, train_images, train_labels, val_images, val_labels, epochs, patience, batch, log):
    torch.manual_seed(config["seed"])
    model = build(config["unfreeze"], config["dropout"])
    params = [p for p in model.parameters() if p.requires_grad]
    optimizer = torch.optim.AdamW(params, lr=config["lr"], weight_decay=config["weight_decay"])
    counts = torch.bincount(train_labels, minlength=len(MOODS)).float()
    weights = counts.sum() / (len(MOODS) * counts.clamp(min=1))
    loss_fn = torch.nn.CrossEntropyLoss(weight=weights, label_smoothing=0.1)
    best = {"macro_f1": -1.0, "epoch": 0, "state": None}
    for epoch in range(1, epochs + 1):
        model.train()
        # BatchNorm stays frozen: too few faces per batch for stable statistics
        for m in model.modules():
            if isinstance(m, torch.nn.BatchNorm2d):
                m.eval()
        order = torch.randperm(len(train_images))
        total = 0.0
        for i in range(0, len(order), batch):
            idx = order[i:i + batch]
            x = torch.stack([AUGMENT(train_images[j]) for j in idx])
            loss = loss_fn(model(x), train_labels[idx])
            optimizer.zero_grad()
            loss.backward()
            optimizer.step()
            total += loss.item() * len(idx)
        val = metrics(predict_moods(model, val_images, baseline=False), val_labels)
        log(f"    epoch {epoch:2d} loss {total / len(order):.4f} val macro-F1 {val['macro_f1']:.3f} acc {val['accuracy']:.3f}")
        if val["macro_f1"] > best["macro_f1"]:
            best = {"macro_f1": val["macro_f1"], "epoch": epoch, "state": copy.deepcopy(model.state_dict())}
        elif epoch - best["epoch"] >= patience:
            break
    model.load_state_dict(best["state"])
    return model, best


def table(name, result):
    lines = [f"**{name}**: accuracy {result['accuracy']:.3f}, macro-F1 {result['macro_f1']:.3f}", "", "| class | precision | recall | F1 | support |", "|---|---|---|---|---|"]
    lines += [f"| {m} | {c['precision']:.3f} | {c['recall']:.3f} | {c['f1']:.3f} | {c['support']} |" for m, c in result["per_class"].items()]
    lines += ["", "| true \\ predicted | " + " | ".join(MOODS) + " |", "|---" * (len(MOODS) + 1) + "|"]
    lines += [f"| {m} | " + " | ".join(str(v) for v in row) + " |" for m, row in zip(MOODS, result["confusion"])]
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--crops", type=Path, default=DATA / "crops", help="output of crop_faces.py")
    parser.add_argument("--test-sessions", default="", help="comma separated, default: last session by name")
    parser.add_argument("--val-sessions", default="", help="comma separated, default: the session before the test one")
    parser.add_argument("--out", type=Path, default=ROOT / "runs" / time.strftime("%Y%m%d-%H%M%S"))
    parser.add_argument("--lrs", default="3e-4,1e-4")
    parser.add_argument("--unfreeze", default="0,1,2", help="last block stages to train besides conv_head and the classifier")
    parser.add_argument("--dropout", type=float, default=0.2)
    parser.add_argument("--weight-decay", type=float, default=1e-4)
    parser.add_argument("--epochs", type=int, default=20)
    parser.add_argument("--patience", type=int, default=5)
    parser.add_argument("--batch", type=int, default=32)
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args()

    random.seed(args.seed)
    np.random.seed(args.seed)
    torch.manual_seed(args.seed)
    args.out.mkdir(parents=True, exist_ok=True)
    log_file = open(args.out / "train.log", "w", encoding="utf-8")

    def log(text):
        print(text)
        log_file.write(text + "\n")
        log_file.flush()

    rows = read_crops(args.crops)
    split = split_sessions(rows, [s for s in args.test_sessions.split(",") if s], [s for s in args.val_sessions.split(",") if s])
    data = {}
    for part, sessions in split.items():
        part_rows = [r for r in rows if r["session"] in sessions]
        data[part] = load(part_rows)
        counts = torch.bincount(data[part][1], minlength=len(MOODS)).tolist()
        log(f"{part}: {', '.join(sessions)} -> {len(part_rows)} crops ({', '.join(f'{m} {c}' for m, c in zip(MOODS, counts))})")
        if not part_rows:
            raise SystemExit(f"{part} split has no crops")

    baseline = pretrained_model()
    before = {part: metrics(predict_moods(baseline, data[part][0], baseline=True), data[part][1]) for part in ("val", "test")}
    log(f"baseline (8 AffectNet classes summed into moods): val macro-F1 {before['val']['macro_f1']:.3f}, test macro-F1 {before['test']['macro_f1']:.3f}")

    trials = []
    best = None
    for lr, unfreeze in itertools.product([float(x) for x in args.lrs.split(",")], [int(x) for x in args.unfreeze.split(",")]):
        config = {"lr": lr, "unfreeze": unfreeze, "dropout": args.dropout, "weight_decay": args.weight_decay, "seed": args.seed}
        log(f"  trial lr {lr:g}, unfreeze {unfreeze}")
        model, result = train_one(config, *data["train"], *data["val"], args.epochs, args.patience, args.batch, log)
        trials.append({**config, "val_macro_f1": result["macro_f1"], "best_epoch": result["epoch"]})
        if best is None or result["macro_f1"] > best[1]["macro_f1"]:
            best = (config, result, model)

    config, result, model = best
    log(f"best: lr {config['lr']:g}, unfreeze {config['unfreeze']}, epoch {result['epoch']}, val macro-F1 {result['macro_f1']:.3f}")
    after = {part: metrics(predict_moods(model, data[part][0], baseline=False), data[part][1]) for part in ("val", "test")}
    log(f"fine-tuned: test macro-F1 {after['test']['macro_f1']:.3f} (baseline {before['test']['macro_f1']:.3f})")

    torch.save({"state_dict": model.state_dict(), "classes": MOODS, "config": config, "split": split}, args.out / "mood_b0.pt")
    report = {"split": split, "affectnet_to_mood": AFFECTNET_TO_MOOD, "trials": trials, "best": {**config, "epoch": result["epoch"]}, "before": before, "after": after}
    (args.out / "metrics.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    md = [f"# Mood model: before vs after\n", f"Split by session. Train: {', '.join(split['train'])}. Val: {', '.join(split['val'])}. Test: {', '.join(split['test'])}.\n", f"Best trial: lr {config['lr']:g}, unfreeze {config['unfreeze']} stages, epoch {result['epoch']}.\n", "## Test\n", table("Before (pretrained HSEmotion B0, classes summed)", before["test"]), table("After (fine-tuned)", after["test"]), "## Validation\n", table("Before", before["val"]), table("After", after["val"]), "## Trials\n", "| lr | unfreeze | best epoch | val macro-F1 |", "|---|---|---|---|"]
    md += [f"| {t['lr']:g} | {t['unfreeze']} | {t['best_epoch']} | {t['val_macro_f1']:.3f} |" for t in trials]
    (args.out / "report.md").write_text("\n".join(md) + "\n", encoding="utf-8")
    log(f"wrote {args.out / 'mood_b0.pt'}, metrics.json, report.md")
    log_file.close()


if __name__ == "__main__":
    main()
