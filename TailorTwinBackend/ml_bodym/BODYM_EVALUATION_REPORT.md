# TailorTwin AI Body Measurement Evaluation Report (Amazon BodyM Dataset)

- **Model Version:** `bodym-ridge-hgb-v1` (0.25 Ridge + 0.75 HistGradientBoosting per measurement)
- **Dataset License:** CC BY-NC 4.0 (Amazon BodyM Non-Commercial)
- **Dataset Splits Used (Zero Subject Overlap):**
  - Train (`train/`): 6134 front+side silhouette pairs across 2018 subjects (85/15 subject-grouped train/val during tuning)
  - Unseen Test A (`testA/`): 1684 pairs across 87 subjects (natural clothing & pose variation)
  - Unseen Test B (`testB/`): 1160 pairs across 400 subjects

## Per-Measurement Evaluation (cm) — Official Test A & Test B

| Measurement (cm) | Val MAE | Val RMSE | Test A MAE (cm) | Test A RMSE (cm) | Test A MAPE | Test B MAE (cm) | Test B RMSE (cm) | Test B MAPE |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| `height` | 0.96 | 1.19 | 0.98 | 1.61 | 0.57% | 1.60 | 3.13 | 0.94% |
| `shoulder-breadth` | 0.68 | 0.87 | 0.76 | 0.94 | 2.14% | 0.98 | 1.29 | 2.79% |
| `chest` | 2.21 | 3.03 | 2.49 | 3.25 | 2.51% | 3.53 | 4.96 | 3.50% |
| `waist` | 2.39 | 3.31 | 2.58 | 3.53 | 3.06% | 3.97 | 5.73 | 4.58% |
| `hip` | 1.80 | 2.48 | 1.91 | 2.51 | 1.93% | 3.06 | 4.26 | 2.93% |
| `arm-length` | 0.80 | 1.06 | 0.95 | 1.19 | 1.92% | 0.99 | 1.42 | 2.04% |
| `bicep` | 1.25 | 1.58 | 1.33 | 1.72 | 4.44% | 1.50 | 1.98 | 4.94% |
| `forearm` | 0.82 | 1.02 | 0.81 | 1.04 | 3.12% | 0.96 | 1.26 | 3.71% |
| `wrist` | 0.50 | 0.64 | 0.50 | 0.61 | 3.04% | 0.62 | 0.81 | 3.75% |
| `thigh` | 1.64 | 2.16 | 1.63 | 2.09 | 3.00% | 2.14 | 2.91 | 3.88% |
| `calf` | 0.81 | 1.06 | 0.84 | 1.06 | 2.30% | 1.20 | 1.68 | 3.20% |
| `ankle` | 0.52 | 0.69 | 0.59 | 0.75 | 2.49% | 0.81 | 1.09 | 3.37% |
| `leg-length` | 1.25 | 1.60 | 1.30 | 1.73 | 1.63% | 1.51 | 2.19 | 1.95% |
| `shoulder-to-crotch` | 1.11 | 1.42 | 1.17 | 1.58 | 1.81% | 1.42 | 2.04 | 2.24% |

## Test B Body-Shape & Gender Subgroup Accuracy (MAE in cm)

| Subgroup | Samples | Chest MAE (cm) | Waist MAE (cm) | Hip MAE (cm) |
|---|---:|---:|---:|---:|
| BMI < 22 | 338 | 3.00 | 3.80 | 2.43 |
| BMI 22 - 28 | 558 | 3.27 | 3.49 | 2.60 |
| BMI > 28 | 264 | 4.77 | 5.19 | 4.85 |
| Female | 687 | 3.53 | 3.93 | 3.06 |
| Male | 473 | 3.54 | 4.02 | 3.07 |

## Important Limitations & Calibration Policy
1. **Silhouette vs Loose Clothing Domain Shift:** Amazon BodyM ground-truth silhouettes come from controlled minimal-clothing captures (Test B) and everyday fitted/casual clothing (Test A). Heavy outerwear, sarees, or loose kurtas increase real-world silhouette width and require GrabCut segmentation review + manual tailor tape verification.
2. **Indian Tailoring Cohort:** No synthetic Indian human measurements were fabricated. Consented customer + tailor verified pairs can be collected via `POST /ai/consent-sample` for future domain fine-tuning after manual quality review.
3. **Error Ranges & Confidence:** Error bounds (`± val_p90_err_cm` / `± val_rmse_cm`) reported in API responses are derived directly from held-out validation residuals rather than fabricated percentages.