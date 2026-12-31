import json
import shutil
from pathlib import Path

import pytest

from enterprise_eval.metrics import INTENT, DATA, KNOWLEDGE, intent_report, build_report, latency, percentile

REPO = Path(__file__).resolve().parents[2]

def test_percentiles_use_linear_interpolation():
    assert percentile([1, 2, 3, 4], .5) == 2.5
    assert percentile([1, 2, 3, 4], .95) == pytest.approx(3.85)
    assert latency([9])["n"] == 1
    with pytest.raises(ValueError):
        latency([-1])
    with pytest.raises(ValueError):
        latency([float("nan")])

def test_report_separates_recomputed_predictions_from_fixture_counts():
    result = build_report(REPO)
    intent = result["intent"]
    assert intent["testSamples"] == 30
    assert intent["advisoryOnly"] and not intent["scoresCalibrated"]
    assert sum(map(sum, intent["models"][intent["selected"]]["confusionMatrix"])) == 30
    assert result["retrieval"]["positiveQueries"] == 34
    assert result["retrieval"]["negativeQueries"] == 6
    assert result["retrieval"]["verifiedReferences"] >= 34
    assert sum(result["correctiveChallenge"]["expectedStatuses"].values()) == 12
    assert not any("evals/results" in item["path"] for item in result["sourceFiles"])


def copy_intent(tmp_path):
    (tmp_path / DATA).parent.mkdir(parents=True)
    shutil.copy(REPO / DATA, tmp_path / DATA)
    shutil.copytree(REPO / INTENT, tmp_path / INTENT)


def test_incomplete_recording_is_rejected(tmp_path):
    copy_intent(tmp_path)
    path = tmp_path / INTENT / "test-predictions.csv"
    path.write_bytes(b"".join(path.read_bytes().splitlines(keepends=True)[:-1]))
    with pytest.raises(ValueError, match="Incomplete"):
        intent_report(tmp_path)


def test_fabricated_score_is_rejected(tmp_path):
    copy_intent(tmp_path)
    path = tmp_path / INTENT / "metrics.json"
    archive = json.loads(path.read_text(encoding="utf-8"))
    archive["results"][archive["selected"]]["test"]["macro_f1"] = -1
    path.write_text(json.dumps(archive), encoding="utf-8")
    with pytest.raises(ValueError, match="scores disagree"):
        intent_report(tmp_path)


def test_reference_is_checked_against_its_actual_document(tmp_path):
    for item in build_report(REPO)["sourceFiles"]:
        destination = tmp_path / item["path"]
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(REPO / item["path"], destination)
    (tmp_path / KNOWLEDGE / "oci-access.md").write_text("No supporting text", encoding="utf-8")
    with pytest.raises(ValueError, match="Reference text"):
        build_report(tmp_path)
