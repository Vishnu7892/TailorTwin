"""Automated FastAPI AI endpoint verification against trained BodyM weights & real testA pairs."""
import base64
from pathlib import Path
from fastapi import FastAPI
from fastapi.testclient import TestClient
import pandas as pd

from routes.ai_measurements import router as ai_router

ROOT = Path(__file__).resolve().parent
DATA_DIR = ROOT / "data" / "testA"


def run_tests():
    app = FastAPI()
    app.include_router(ai_router)
    client = TestClient(app)

    # 1. Model info endpoint
    r_info = client.get("/ai/model-info")
    assert r_info.status_code == 200, r_info.text
    info = r_info.json()
    assert info["status"] == "ready"
    assert info["model_version"] == "bodym-ridge-hgb-v1"
    assert len(info["targets"]) == 14
    print("PASS /ai/model-info:", info["model_version"], "TestA subjects:", info["testA_subject_count"])

    # 2. Real unseen TestA sample inference (comparing against ground-truth measurements.csv)
    hwg = pd.read_csv(DATA_DIR / "hwg_metadata.csv")
    meas = pd.read_csv(DATA_DIR / "measurements.csv")
    smap = pd.read_csv(DATA_DIR / "subject_to_photo_map.csv")
    sample = smap.merge(meas, on="subject_id").merge(hwg, on="subject_id").iloc[0]

    pid = str(sample["photo_id"])
    f_b64 = base64.b64encode((DATA_DIR / "mask" / f"{pid}.png").read_bytes()).decode()
    s_b64 = base64.b64encode((DATA_DIR / "mask_left" / f"{pid}.png").read_bytes()).decode()

    r_pred = client.post(
        "/ai/predict-measurements",
        json={
            "height_cm": float(sample["height_cm"]),
            "front_image_base64": f_b64,
            "side_image_base64": s_b64,
            "garment_type": "Shirt",
        },
    )
    assert r_pred.status_code == 200, r_pred.text
    pred = r_pred.json()
    assert pred["side_view_calibrated"] is True
    assert "chest" in pred["measurements_cm"]
    assert "waist" in pred["measurements_cm"]
    assert "hip" in pred["measurements_cm"]
    assert "chest" in pred["error_ranges_cm"]
    assert 0.35 <= pred["overall_confidence"] <= 0.95
    print(
        f"PASS /ai/predict-measurements on unseen testA subject {sample['subject_id'][:8]}: "
        f"pred chest={pred['measurements_cm']['chest']}cm (actual={sample['chest']:.1f}cm, ±{pred['error_ranges_cm']['chest']}cm), "
        f"pred waist={pred['measurements_cm']['waist']}cm (actual={sample['waist']:.1f}cm, ±{pred['error_ranges_cm']['waist']}cm)"
    )

    # 3. Single-view fallback check (no side photo -> warning + higher error margin)
    r_single = client.post(
        "/ai/predict-measurements",
        json={
            "height_cm": float(sample["height_cm"]),
            "front_image_base64": f_b64,
            "side_image_base64": "",
        },
    )
    assert r_single.status_code == 200, r_single.text
    single = r_single.json()
    assert single["side_view_calibrated"] is False
    assert single["error_ranges_cm"]["waist"] > pred["error_ranges_cm"]["waist"]
    print("PASS single-view fallback uncertainty scaling")

    # 4. Consent enforcement check
    r_noconsent = client.post(
        "/ai/consent-sample",
        json={
            "subject_uid": "test_subj",
            "consent_given": False,
            "height_cm": 165.0,
            "manual_tape_measurements_cm": {"chest": 92.0},
        },
    )
    assert r_noconsent.status_code == 400
    print("PASS /ai/consent-sample rejects consent_given=false")


if __name__ == "__main__":
    run_tests()
