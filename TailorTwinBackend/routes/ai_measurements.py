from __future__ import annotations

import base64
import json
from pathlib import Path
import time
from typing import Dict, List, Optional, Tuple

import cv2
from fastapi import APIRouter, HTTPException
import joblib
import numpy as np
from pydantic import BaseModel, Field

from ml_bodym.feature_extractor import (
    extract_features_from_masks,
    segment_person_mask_from_rgb,
    validate_rgb_photo_quality,
)

router = APIRouter(prefix="/ai", tags=["AI Body Measurement"])

BACKEND_ROOT = Path(__file__).resolve().parent.parent
ARTIFACT_PATH = BACKEND_ROOT / "ml_bodym" / "artifacts" / "bodym_model_v1.joblib"
CONSENT_DIR = BACKEND_ROOT / "ml_bodym" / "consent_data"

_MODEL_CACHE: Optional[dict] = None


def _get_bundle() -> dict:
    global _MODEL_CACHE
    if _MODEL_CACHE is None:
        if not ARTIFACT_PATH.exists():
            raise HTTPException(
                status_code=503,
                detail="Trained BodyM model weights not found. Run ml_bodym/train_bodym.py first.",
            )
        _MODEL_CACHE = joblib.load(ARTIFACT_PATH)
    return _MODEL_CACHE


def _decode_b64_image(b64_str: str) -> Optional[np.ndarray]:
    if not b64_str:
        return None
    raw_b64 = b64_str.split(",")[-1].strip()
    try:
        arr = np.frombuffer(base64.b64decode(raw_b64), dtype=np.uint8)
        return cv2.imdecode(arr, cv2.IMREAD_COLOR)
    except Exception:
        return None


def _mask_from_input(img_bgr: np.ndarray) -> Tuple[np.ndarray, float]:
    """Return binary silhouette mask and segmentation quality score [0..1]."""
    gray = cv2.cvtColor(img_bgr, cv2.COLOR_BGR2GRAY)
    bimodal = float(np.mean((gray < 15) | (gray > 240)))
    if bimodal > 0.94:
        fg = np.where(gray > 127, 255, 0).astype(np.uint8)
    else:
        fg = segment_person_mask_from_rgb(img_bgr)
    frac = float(np.count_nonzero(fg > 127)) / float(max(1, fg.size))
    # Reasonable full-body silhouette occupies ~6% to 55% of frame area
    if frac < 0.03 or frac > 0.80:
        return fg, 0.35
    return fg, 0.82


class PredictMeasurementsBase64Request(BaseModel):
    height_cm: float = Field(ge=110.0, le=220.0)
    front_image_base64: str
    side_image_base64: str = ""
    garment_type: str = "Custom"


class ConsentSampleRequest(BaseModel):
    subject_uid: str
    consent_given: bool
    height_cm: float = Field(ge=110.0, le=220.0)
    manual_tape_measurements_cm: Dict[str, float]
    ai_predictions_cm: Dict[str, float] = {}
    front_image_base64: str = ""
    side_image_base64: str = ""
    verified_by_tailor_id: str = ""
    notes: str = ""


class VerifyCorrectionRequest(BaseModel):
    measurement_id: str
    customer_id: str
    tailor_id: str
    order_id: str = ""
    original_ai_cm: Dict[str, float]
    corrected_tape_cm: Dict[str, float]
    verification_status: str = "Verified by Tailor"
    notes: str = ""


@router.get("/model-info")
def get_model_info():
    bundle = _get_bundle()
    return {
        "status": "ready",
        "model_version": bundle["model_version"],
        "license": bundle["license"],
        "targets": bundle["targets"],
        "train_photo_count": bundle["train_photo_count"],
        "train_subject_count": bundle["train_subject_count"],
        "testA_subject_count": bundle["testA_subject_count"],
        "testB_subject_count": bundle["testB_subject_count"],
        "testA_photo_metrics": bundle["testA_photo_metrics"],
        "testB_photo_metrics": bundle["testB_photo_metrics"],
    }


@router.post("/predict-measurements")
def predict_measurements(payload: PredictMeasurementsBase64Request):
    bundle = _get_bundle()
    front_bgr = _decode_b64_image(payload.front_image_base64)
    if front_bgr is None:
        raise HTTPException(status_code=400, detail="Invalid or unreadable front image.")

    warnings: List[str] = validate_rgb_photo_quality(front_bgr, "Front photo")
    front_mask, f_qual = _mask_from_input(front_bgr)
    if f_qual < 0.5:
        warnings.append("Front silhouette contrast against background is weak; confirm measurements manually.")

    side_bgr = _decode_b64_image(payload.side_image_base64) if payload.side_image_base64 else None
    side_calibrated = False
    if side_bgr is not None:
        warnings.extend(validate_rgb_photo_quality(side_bgr, "Side photo"))
        side_mask, s_qual = _mask_from_input(side_bgr)
        if s_qual < 0.5:
            warnings.append("Side silhouette contrast is low; circumference uncertainty is higher.")
        side_calibrated = True
    else:
        # Synthetic lateral depth mask fallback scaled horizontally when user skipped side view
        fh, fw = front_mask.shape
        side_mask = cv2.resize(front_mask, (max(16, int(fw * 0.68)), fh))
        pad_x = max(0, fw - side_mask.shape[1])
        side_mask = cv2.copyMakeBorder(side_mask, 0, 0, pad_x // 2, pad_x - pad_x // 2, cv2.BORDER_CONSTANT, value=0)
        warnings.append("No side photograph supplied; circumference predictions rely on front-view fallback (+35% error margin).")

    try:
        feat_vec = extract_features_from_masks(front_mask, side_mask, payload.height_cm).reshape(1, -1)
    except ValueError as e:
        raise HTTPException(status_code=422, detail=f"Full body not clearly detected: {str(e)}")

    models = bundle["models"]
    domain_factor = 1.0 if side_calibrated else 1.35
    if warnings:
        domain_factor *= 1.15

    bodym_cm: Dict[str, float] = {}
    confidences: Dict[str, float] = {}
    error_ranges_cm: Dict[str, float] = {}

    for target, m_dict in models.items():
        w_r, w_h = m_dict["weights"]
        pred = float(w_r * m_dict["ridge"].predict(feat_vec)[0] + w_h * m_dict["hgb"].predict(feat_vec)[0])
        if target == "height":
            pred = payload.height_cm
        val_rmse = float(m_dict["val_rmse_cm"])
        err_cm = round(max(0.5, val_rmse * domain_factor), 2)
        # Grounded empirical confidence from relative validation error & capture quality
        rel_err = err_cm / max(abs(pred), 10.0)
        conf = round(max(0.35, min(0.95, (1.0 - min(0.45, rel_err * 3.0)) * (0.94 if side_calibrated else 0.78))), 3)

        camel_key = {
            "shoulder-breadth": "shoulderBreadth",
            "arm-length": "armLength",
            "leg-length": "legLength",
            "shoulder-to-crotch": "shoulderToCrotch",
        }.get(target, target)

        bodym_cm[camel_key] = round(pred, 1)
        confidences[camel_key] = conf
        error_ranges_cm[camel_key] = err_cm

    # Map helpful tailoring keys alongside BodyM keys
    bodym_cm["bust"] = bodym_cm.get("chest", 92.0)
    bodym_cm["shoulder"] = round(bodym_cm.get("shoulderBreadth", 38.0) * 1.05, 1)
    bodym_cm["sleeveLength"] = bodym_cm.get("armLength", 56.0)
    bodym_cm["outseam"] = round(bodym_cm.get("legLength", 78.0) * 1.25, 1)
    bodym_cm["inseam"] = bodym_cm.get("legLength", 76.0)
    confidences["bust"] = confidences.get("chest", 0.75)
    error_ranges_cm["bust"] = error_ranges_cm.get("chest", 3.5)

    overall_conf = round(float(np.mean(list(confidences.values()))), 3)
    return {
        "status": "success",
        "model_version": bundle["model_version"],
        "unit": "cm",
        "side_view_calibrated": side_calibrated,
        "overall_confidence": overall_conf,
        "measurements_cm": bodym_cm,
        "confidence_values": confidences,
        "error_ranges_cm": error_ranges_cm,
        "warnings": warnings,
        "verification_required": True,
    }


@router.post("/consent-sample")
def record_consent_sample(payload: ConsentSampleRequest):
    if not payload.consent_given:
        raise HTTPException(status_code=400, detail="Explicit participant consent (consent_given=true) is required.")
    if not payload.manual_tape_measurements_cm:
        raise HTTPException(status_code=400, detail="Manual tape ground-truth measurements are required.")

    CONSENT_DIR.mkdir(parents=True, exist_ok=True)
    record = {
        "sample_id": f"cs_{int(time.time() * 1000)}_{payload.subject_uid[:8]}",
        "subject_uid": payload.subject_uid,
        "consent_given": True,
        "height_cm": payload.height_cm,
        "manual_tape_measurements_cm": payload.manual_tape_measurements_cm,
        "ai_predictions_cm": payload.ai_predictions_cm,
        "verified_by_tailor_id": payload.verified_by_tailor_id,
        "notes": payload.notes,
        "qa_approved_for_training": False,
        "created_at": int(time.time() * 1000),
    }
    with open(CONSENT_DIR / "samples.jsonl", "a", encoding="utf-8") as f:
        f.write(json.dumps(record) + "\n")
    return {"status": "recorded", "sample_id": record["sample_id"], "qa_approved_for_training": False}


@router.post("/verify-correction")
def record_tailor_correction(payload: VerifyCorrectionRequest):
    CONSENT_DIR.mkdir(parents=True, exist_ok=True)
    record = {
        "correction_id": f"cor_{int(time.time() * 1000)}",
        "measurement_id": payload.measurement_id,
        "customer_id": payload.customer_id,
        "tailor_id": payload.tailor_id,
        "order_id": payload.order_id,
        "original_ai_cm": payload.original_ai_cm,
        "corrected_tape_cm": payload.corrected_tape_cm,
        "verification_status": payload.verification_status,
        "notes": payload.notes,
        "timestamp": int(time.time() * 1000),
    }
    with open(CONSENT_DIR / "corrections.jsonl", "a", encoding="utf-8") as f:
        f.write(json.dumps(record) + "\n")
    return {"status": "saved", "correction_id": record["correction_id"]}
