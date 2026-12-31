"""Check enterprise fixtures and recompute held-out classification scores offline."""
import csv
from collections import Counter
import argparse
import hashlib
import json
import math
import platform
import statistics
from pathlib import Path

INTENT = Path("evals/enterprise/20261231/intent")
DATA = Path("ml-intent/data/intent-v2-enterprise.jsonl")
RETRIEVAL = Path("evals/retrieval-v2-enterprise.jsonl")
CHALLENGE = Path("evals/evidence-challenge-v2-enterprise.json")
KNOWLEDGE = Path("backend/src/main/resources/knowledge")


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))

def read_lines(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8-sig").splitlines() if line.strip()]

def percentile(values, q):
    ordered = sorted(values)
    pos = (len(ordered) - 1) * q
    lo, hi = math.floor(pos), math.ceil(pos)
    return ordered[lo] + (ordered[hi] - ordered[lo]) * (pos - lo)

def latency(values, definition='recorded evaluation turn duration; not TTFT or load-test latency'):
    if not values:
        return {"n": 0, "meanMs": None, "p50Ms": None, "p95Ms": None}
    if any(not isinstance(v, (int, float)) or not math.isfinite(v) or v < 0 for v in values):
        raise ValueError("Invalid recorded duration")
    return {"n": len(values), "meanMs": statistics.mean(values),
            "p50Ms": percentile(values, .5), "p95Ms": percentile(values, .95),
            "minMs": min(values), "maxMs": max(values),
            "definition": definition}

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def by_id(rows):
    indexed = {row["id"]: row for row in rows}
    if not rows or len(indexed) != len(rows) or not all(indexed):
        raise ValueError("Missing or duplicate evaluation IDs")
    return indexed


def intent_report(repo):
    data = read_lines(repo / DATA)
    by_id(data)
    truth = by_id([row for row in data if row["split"] == "test"])
    recorded = read_json(repo / INTENT / "metrics.json")
    if recorded["dataset"]["sha256"] != digest(repo / DATA):
        raise ValueError("Intent dataset checksum mismatch")
    if Counter(row["split"] for row in data) != recorded["dataset"]["split_counts"]:
        raise ValueError("Incorrect split counts")
    with (repo / INTENT / "test-predictions.csv").open(encoding="utf-8-sig", newline="") as stream:
        predictions = by_id(list(csv.DictReader(stream)))
    if truth.keys() != predictions.keys():
        raise ValueError("Incomplete held-out predictions")
    for key, row in truth.items():
        if any(predictions[key][field] != row[field] for field in ("group", "split", "text", "label")):
            raise ValueError("Prediction and test fixture disagree")
    labels = recorded["labels"]
    if len(labels) != len(set(labels)) or set(labels) != {r["label"] for r in truth.values()}:
        raise ValueError("Inconsistent intent classes")
    models = {}
    for name, result in recorded["results"].items():
        matrix = [[0 for _ in labels] for _ in labels]
        for key, row in truth.items():
            matrix[labels.index(row["label"])][labels.index(predictions[key][name])] += 1
        correct = sum(row[i] for i, row in enumerate(matrix))
        accuracy = correct / len(truth)
        # Each class occurs in the held-out split. F1 = 2 TP / (gold count + predicted count).
        macro_f1 = statistics.mean(2 * row[i] / (sum(row) + sum(col[i] for col in matrix))
                                   for i, row in enumerate(matrix))
        test = result["test"]
        if (matrix != test["confusion_matrix"] or not math.isclose(accuracy, test["accuracy"])
                or not math.isclose(macro_f1, test["macro_f1"])):
            raise ValueError("Recorded scores disagree with predictions")
        models[name] = {"correct": correct, "accuracy": accuracy, "macroF1": macro_f1,
                        "confusionMatrix": matrix}
    selected = recorded["selected"]
    if selected not in models or recorded["scores_calibrated"] is not False:
        raise ValueError("Unexpected model selection or calibration claim")
    accepted = sum(not row["fallback"] for row in predictions.values())
    if accepted != recorded["shadow_test"]["accepted"]:
        raise ValueError("Advisory coverage mismatch")
    return {"samples": len(data), "splitCounts": recorded["dataset"]["split_counts"],
            "testSamples": len(truth), "selected": selected, "models": models, "labels": labels,
            "advisoryOnly": True, "nonFallback": accepted, "scoresCalibrated": False}


def build_report(repo):
    catalog = KNOWLEDGE / "catalog.txt"
    documents = {}
    files = [DATA, INTENT / "metrics.json", INTENT / "test-predictions.csv", RETRIEVAL, CHALLENGE, catalog]
    for name in (repo / catalog).read_text(encoding="utf-8-sig").splitlines():
        name = name.strip()
        if not name or name.startswith("#"):
            continue
        if Path(name).name != name or name in (".", "..") or "\\" in name:
            raise ValueError("Unexpected knowledge file name")
        documents["knowledge/" + name] = (repo / KNOWLEDGE / name).read_text(encoding="utf-8-sig")
        files.append(KNOWLEDGE / name)
    cases = by_id(read_lines(repo / RETRIEVAL))
    evidence = [entry for case in cases.values() for entry in case["evidence"]]
    positives = sum(bool(case["evidence"]) for case in cases.values())
    if not 0 < positives < len(cases):
        raise ValueError("Include both answerable and unsupported questions")
    for entry in evidence:
        if not entry["quote"].strip() or entry["quote"] not in documents.get(entry["source"], ""):
            raise ValueError("Reference text missing from enterprise knowledge base")
    challenges = by_id(read_json(repo / CHALLENGE))
    return {
        "schemaVersion": 1,
        "scope": "enterprise fixtures; offline verification, no live inference",
        "environment": {"python": platform.python_version(), "platform": platform.platform()},
        "intent": intent_report(repo),
        "retrieval": {"positiveQueries": positives, "negativeQueries": len(cases) - positives,
                      "verifiedReferences": len(evidence), "documents": len(documents),
                      "categories": dict(Counter(case["category"] for case in cases.values()))},
        "correctiveChallenge": {"total": len(challenges),
                                "expectedStatuses": dict(Counter(c["status"] for c in challenges.values()))},
        "sourceFiles": [{"path": path.as_posix(), "sha256": digest(repo / path)} for path in files],
        "limits": ["Intent scores are from a synthetic fixed split, not production performance.",
                   "Reference and challenge counts describe test inputs, not measured recall or accuracy.",
                   "Advisory model predictions cannot authorise actions."],
    }


def markdown(report):
    intent = report["intent"]
    retrieval = report["retrieval"]
    lines = ["# Oracle Ecosystem Support AI · 企业支持评测", "",
             f'从 {intent["samples"]} 条合成样本中核对 {intent["testSamples"]} 条留出测试预测。'
             f'验证集选定模型：{intent["selected"]}；离线建议未触发回退：{intent["nonFallback"]} 条。',
             "模型仅供离线比较，不能授权业务操作。", "",
             "| 模型 | 正确数 | 准确率 | 宏平均 F1 |", "|---|---:|---:|---:|"]
    for name, scores in intent["models"].items():
        lines.append(f'| {name} | {scores["correct"]} | {scores["accuracy"]:.1%} | {scores["macroF1"]:.3f} |')
    lines += ["", f'知识库共 {retrieval["documents"]} 篇资料；检索集包含 {retrieval["positiveQueries"]} 道有据问题和'
              f' {retrieval["negativeQueries"]} 道无据问题，已在原文核对 {retrieval["verifiedReferences"]} 条引用。',
              f'纠错挑战集共 {report["correctiveChallenge"]["total"]} 题。题量和引用核对不代表在线检索召回率或回答准确率。',
              "", "仅重算合成数据与固定预测，未调用云模型或业务数据库。输入文件及其 SHA-256 见 metrics.json。", ""]
    return "\n".join(lines)


def write_report(repo, output):
    report = build_report(repo)
    output.mkdir(parents=True, exist_ok=True)
    (output / "metrics.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (output / "REPORT.md").write_text(markdown(report), encoding="utf-8")
    return report

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--repo", type=Path, default=Path(__file__).resolve().parents[2])
    p.add_argument("--output", type=Path, required=True)
    args = p.parse_args()
    write_report(args.repo.resolve(), args.output.resolve())
    print("PROJECT_METRICS_OK")
