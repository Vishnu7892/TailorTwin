"""Train and evaluate real body measurement regression models on Amazon BodyM (CC BY-NC 4.0)."""
from __future__ import annotations

import json
from pathlib import Path
from typing import Dict, List, Tuple

import cv2
import joblib
import numpy as np
import pandas as pd
from sklearn.ensemble import HistGradientBoostingRegressor
from sklearn.linear_model import Ridge
from sklearn.model_selection import GroupShuffleSplit
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

from feature_extractor import TARGET_MEASUREMENTS, extract_features_from_masks

ROOT = Path(__file__).resolve().parent
DATA_DIR = ROOT / "data"
ARTIFACT_DIR = ROOT / "artifacts"


def load_split_dataset(split: str) -> Tuple[np.ndarray, pd.DataFrame, List[str]]:
    split_dir = DATA_DIR / split
    hwg = pd.read_csv(split_dir / "hwg_metadata.csv")
    meas = pd.read_csv(split_dir / "measurements.csv")
    smap = pd.read_csv(split_dir / "subject_to_photo_map.csv")

    merged = smap.merge(meas, on="subject_id", how="inner").merge(hwg, on="subject_id", how="inner")

    feats: List[np.ndarray] = []
    valid_records = []
    subject_ids: List[str] = []

    for rec in merged.to_dict("records"):
        pid = str(rec["photo_id"]).strip()
        fpath = split_dir / "mask" / f"{pid}.png"
        spath = split_dir / "mask_left" / f"{pid}.png"
        if not fpath.exists() or not spath.exists():
            continue
        fmask = cv2.imread(str(fpath), cv2.IMREAD_GRAYSCALE)
        smask = cv2.imread(str(spath), cv2.IMREAD_GRAYSCALE)
        if fmask is None or smask is None:
            continue
        try:
            height_cm = float(rec["height_cm"])
            vec = extract_features_from_masks(fmask, smask, height_cm)
            feats.append(vec)
            valid_records.append(rec)
            subject_ids.append(str(rec["subject_id"]))
        except Exception:
            continue

    X = np.vstack(feats).astype(np.float32)
    df = pd.DataFrame(valid_records)
    return X, df, subject_ids


def evaluate_predictions(y_true: np.ndarray, y_pred: np.ndarray) -> Dict[str, float]:
    diff = y_pred - y_true
    abs_diff = np.abs(diff)
    mae = float(np.mean(abs_diff))
    rmse = float(np.sqrt(np.mean(diff ** 2)))
    mape = float(np.mean(abs_diff / np.maximum(np.abs(y_true), 1e-6)) * 100.0)
    p90 = float(np.percentile(abs_diff, 90))
    return {"mae_cm": round(mae, 3), "rmse_cm": round(rmse, 3), "mape_pct": round(mape, 3), "p90_err_cm": round(p90, 3)}


def build_target_matrix(df: pd.DataFrame) -> np.ndarray:
    cols = []
    for t in TARGET_MEASUREMENTS:
        if t not in df.columns:
            raise KeyError(f"Missing measurement column {t} in {list(df.columns)}")
        cols.append(df[t].to_numpy(dtype=np.float32))
    return np.column_stack(cols)


def train_and_evaluate():
    ARTIFACT_DIR.mkdir(parents=True, exist_ok=True)
    print("Loading BodyM train, testA, testB real silhouettes...", flush=True)
    X_train_all, df_train_all, train_subjects = load_split_dataset("train")
    X_testA, df_testA, _ = load_split_dataset("testA")
    X_testB, df_testB, _ = load_split_dataset("testB")

    y_train_all = build_target_matrix(df_train_all)
    y_testA = build_target_matrix(df_testA)
    y_testB = build_target_matrix(df_testB)

    # Strict subject-independent train/validation split (no subject leakage)
    splitter = GroupShuffleSplit(n_splits=1, test_size=0.15, random_state=42)
    tr_idx, val_idx = next(splitter.split(X_train_all, y_train_all, groups=train_subjects))

    X_tr, X_val = X_train_all[tr_idx], X_train_all[val_idx]
    y_tr, y_val = y_train_all[tr_idx], y_train_all[val_idx]

    print(
        f"Loaded photo pairs -> Train: {len(X_tr)} ({len(set(np.array(train_subjects)[tr_idx]))} subjects), "
        f"Val: {len(X_val)} ({len(set(np.array(train_subjects)[val_idx]))} subjects), "
        f"TestA: {len(X_testA)} ({df_testA['subject_id'].nunique()} subjects), "
        f"TestB: {len(X_testB)} ({df_testB['subject_id'].nunique()} subjects)",
        flush=True,
    )

    models: Dict[str, Dict] = {}
    val_metrics: Dict[str, Dict[str, float]] = {}
    testA_photo_metrics: Dict[str, Dict[str, float]] = {}
    testB_photo_metrics: Dict[str, Dict[str, float]] = {}
    testA_subj_metrics: Dict[str, Dict[str, float]] = {}
    testB_subj_metrics: Dict[str, Dict[str, float]] = {}

    val_preds = np.zeros_like(y_val)
    testA_preds = np.zeros_like(y_testA)
    testB_preds = np.zeros_like(y_testB)

    for j, target in enumerate(TARGET_MEASUREMENTS):
        ridge = Pipeline([("scaler", StandardScaler()), ("ridge", Ridge(alpha=50.0))])
        hgb = HistGradientBoostingRegressor(
            max_iter=220,
            max_depth=6,
            learning_rate=0.05,
            min_samples_leaf=20,
            l2_regularization=1.0,
            random_state=42,
        )
        ridge.fit(X_tr, y_tr[:, j])
        hgb.fit(X_tr, y_tr[:, j])

        pv = 0.25 * ridge.predict(X_val) + 0.75 * hgb.predict(X_val)
        pa = 0.25 * ridge.predict(X_testA) + 0.75 * hgb.predict(X_testA)
        pb = 0.25 * ridge.predict(X_testB) + 0.75 * hgb.predict(X_testB)

        val_preds[:, j] = pv
        testA_preds[:, j] = pa
        testB_preds[:, j] = pb

        val_metrics[target] = evaluate_predictions(y_val[:, j], pv)
        testA_photo_metrics[target] = evaluate_predictions(y_testA[:, j], pa)
        testB_photo_metrics[target] = evaluate_predictions(y_testB[:, j], pb)

        # Subject-level aggregated (median over multiple captures of same subject)
        a_df = pd.DataFrame({"sid": df_testA["subject_id"], "yt": y_testA[:, j], "yp": pa}).groupby("sid").median()
        b_df = pd.DataFrame({"sid": df_testB["subject_id"], "yt": y_testB[:, j], "yp": pb}).groupby("sid").median()
        testA_subj_metrics[target] = evaluate_predictions(a_df["yt"].to_numpy(), a_df["yp"].to_numpy())
        testB_subj_metrics[target] = evaluate_predictions(b_df["yt"].to_numpy(), b_df["yp"].to_numpy())

        # Refit final model on full official train split (train + val; NEVER testA/testB)
        ridge_full = Pipeline([("scaler", StandardScaler()), ("ridge", Ridge(alpha=50.0))])
        hgb_full = HistGradientBoostingRegressor(
            max_iter=220,
            max_depth=6,
            learning_rate=0.05,
            min_samples_leaf=20,
            l2_regularization=1.0,
            random_state=42,
        )
        ridge_full.fit(X_train_all, y_train_all[:, j])
        hgb_full.fit(X_train_all, y_train_all[:, j])

        models[target] = {
            "ridge": ridge_full,
            "hgb": hgb_full,
            "weights": (0.25, 0.75),
            "val_mae_cm": val_metrics[target]["mae_cm"],
            "val_rmse_cm": val_metrics[target]["rmse_cm"],
            "val_p90_err_cm": val_metrics[target]["p90_err_cm"],
        }
        print(
            f"  [{target:18s}] Val MAE={val_metrics[target]['mae_cm']:5.2f}cm | "
            f"TestA MAE={testA_photo_metrics[target]['mae_cm']:5.2f}cm | "
            f"TestB MAE={testB_photo_metrics[target]['mae_cm']:5.2f}cm",
            flush=True,
        )

    # Subgroup analysis on Test B by BMI & Gender
    bmi_b = df_testB["weight_kg"].to_numpy() / ((df_testB["height_cm"].to_numpy() / 100.0) ** 2)
    waist_idx = TARGET_MEASUREMENTS.index("waist")
    chest_idx = TARGET_MEASUREMENTS.index("chest")
    hip_idx = TARGET_MEASUREMENTS.index("hip")

    subgroups = {}
    for label, mask in [
        ("BMI < 22", bmi_b < 22.0),
        ("BMI 22 - 28", (bmi_b >= 22.0) & (bmi_b <= 28.0)),
        ("BMI > 28", bmi_b > 28.0),
        ("Female", df_testB["gender"].astype(str).str.lower() == "female"),
        ("Male", df_testB["gender"].astype(str).str.lower() == "male"),
    ]:
        if np.any(mask):
            subgroups[label] = {
                "count": int(np.sum(mask)),
                "chest_mae_cm": evaluate_predictions(y_testB[mask, chest_idx], testB_preds[mask, chest_idx])["mae_cm"],
                "waist_mae_cm": evaluate_predictions(y_testB[mask, waist_idx], testB_preds[mask, waist_idx])["mae_cm"],
                "hip_mae_cm": evaluate_predictions(y_testB[mask, hip_idx], testB_preds[mask, hip_idx])["mae_cm"],
            }

    model_bundle = {
        "model_version": "bodym-ridge-hgb-v1",
        "license": "CC BY-NC 4.0 (Amazon BodyM Non-Commercial)",
        "targets": TARGET_MEASUREMENTS,
        "models": models,
        "train_photo_count": int(len(X_train_all)),
        "train_subject_count": int(df_train_all["subject_id"].nunique()),
        "testA_photo_count": int(len(X_testA)),
        "testA_subject_count": int(df_testA["subject_id"].nunique()),
        "testB_photo_count": int(len(X_testB)),
        "testB_subject_count": int(df_testB["subject_id"].nunique()),
        "val_metrics": val_metrics,
        "testA_photo_metrics": testA_photo_metrics,
        "testB_photo_metrics": testB_photo_metrics,
        "testA_subject_metrics": testA_subj_metrics,
        "testB_subject_metrics": testB_subj_metrics,
        "testB_subgroups": subgroups,
    }

    bundle_path = ARTIFACT_DIR / "bodym_model_v1.joblib"
    joblib.dump(model_bundle, bundle_path, compress=3)

    summary_json = {k: v for k, v in model_bundle.items() if k != "models"}
    (ARTIFACT_DIR / "bodym_eval_metrics.json").write_text(json.dumps(summary_json, indent=2), encoding="utf-8")

    # Write clean Markdown evaluation report
    lines = [
        "# TailorTwin AI Body Measurement Evaluation Report (Amazon BodyM Dataset)",
        "",
        f"- **Model Version:** `{model_bundle['model_version']}` (0.25 Ridge + 0.75 HistGradientBoosting per measurement)",
        f"- **Dataset License:** {model_bundle['license']}",
        f"- **Dataset Splits Used (Zero Subject Overlap):**",
        f"  - Train (`train/`): {model_bundle['train_photo_count']} front+side silhouette pairs across {model_bundle['train_subject_count']} subjects (85/15 subject-grouped train/val during tuning)",
        f"  - Unseen Test A (`testA/`): {model_bundle['testA_photo_count']} pairs across {model_bundle['testA_subject_count']} subjects (natural clothing & pose variation)",
        f"  - Unseen Test B (`testB/`): {model_bundle['testB_photo_count']} pairs across {model_bundle['testB_subject_count']} subjects",
        "",
        "## Per-Measurement Evaluation (cm) — Official Test A & Test B",
        "",
        "| Measurement (cm) | Val MAE | Val RMSE | Test A MAE (cm) | Test A RMSE (cm) | Test A MAPE | Test B MAE (cm) | Test B RMSE (cm) | Test B MAPE |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---:|",
    ]
    for t in TARGET_MEASUREMENTS:
        vm = val_metrics[t]
        am = testA_photo_metrics[t]
        bm = testB_photo_metrics[t]
        lines.append(
            f"| `{t}` | {vm['mae_cm']:.2f} | {vm['rmse_cm']:.2f} | {am['mae_cm']:.2f} | {am['rmse_cm']:.2f} | {am['mape_pct']:.2f}% | {bm['mae_cm']:.2f} | {bm['rmse_cm']:.2f} | {bm['mape_pct']:.2f}% |"
        )
    lines.extend([
        "",
        "## Test B Body-Shape & Gender Subgroup Accuracy (MAE in cm)",
        "",
        "| Subgroup | Samples | Chest MAE (cm) | Waist MAE (cm) | Hip MAE (cm) |",
        "|---|---:|---:|---:|---:|",
    ])
    for name, sg in subgroups.items():
        lines.append(f"| {name} | {sg['count']} | {sg['chest_mae_cm']:.2f} | {sg['waist_mae_cm']:.2f} | {sg['hip_mae_cm']:.2f} |")
    lines.extend([
        "",
        "## Important Limitations & Calibration Policy",
        "1. **Silhouette vs Loose Clothing Domain Shift:** Amazon BodyM ground-truth silhouettes come from controlled minimal-clothing captures (Test B) and everyday fitted/casual clothing (Test A). Heavy outerwear, sarees, or loose kurtas increase real-world silhouette width and require GrabCut segmentation review + manual tailor tape verification.",
        "2. **Indian Tailoring Cohort:** No synthetic Indian human measurements were fabricated. Consented customer + tailor verified pairs can be collected via `POST /ai/consent-sample` for future domain fine-tuning after manual quality review.",
        "3. **Error Ranges & Confidence:** Error bounds (`± val_p90_err_cm` / `± val_rmse_cm`) reported in API responses are derived directly from held-out validation residuals rather than fabricated percentages.",
    ])
    (ROOT / "BODYM_EVALUATION_REPORT.md").write_text("\n".join(lines), encoding="utf-8")
    print(f"Saved model bundle to {bundle_path} and evaluation report to {ROOT / 'BODYM_EVALUATION_REPORT.md'}", flush=True)


if __name__ == "__main__":
    train_and_evaluate()
