"""Anthropometric feature extraction & image quality checks for front/side silhouettes and RGB photos."""
from __future__ import annotations

import math
from typing import Dict, List, Optional, Tuple

import cv2
import numpy as np

NUM_SLICES = 48

TARGET_MEASUREMENTS = [
    "height",
    "shoulder-breadth",
    "chest",
    "waist",
    "hip",
    "arm-length",
    "bicep",
    "forearm",
    "wrist",
    "thigh",
    "calf",
    "ankle",
    "leg-length",
    "shoulder-to-crotch",
]


def _contiguous_runs(row_bool: np.ndarray) -> List[Tuple[int, int]]:
    """Return (start, end_exclusive) index runs of True pixels in a 1D boolean slice."""
    if not np.any(row_bool):
        return []
    padded = np.concatenate(([False], row_bool, [False]))
    diffs = np.diff(padded.astype(np.int8))
    starts = np.where(diffs == 1)[0]
    ends = np.where(diffs == -1)[0]
    return list(zip(starts.tolist(), ends.tolist()))


def _largest_center_run_width(row_bool: np.ndarray, center_x: float) -> Tuple[int, int]:
    """Return (total_outer_span_px, central_body_segment_px) for row silhouette."""
    runs = _contiguous_runs(row_bool)
    if not runs:
        return 0, 0
    total_span = runs[-1][1] - runs[0][0]
    # Pick the segment closest to horizontal body centerline or widest body core
    best_seg = max(
        runs,
        key=lambda r: (r[1] - r[0]) - 0.35 * abs(((r[0] + r[1]) * 0.5) - center_x),
    )
    return total_span, (best_seg[1] - best_seg[0])


def _ellipse_perimeter(width_cm: float, depth_cm: float) -> float:
    a = max(width_cm, 0.2) * 0.5
    b = max(depth_cm, 0.2) * 0.5
    return math.pi * (3.0 * (a + b) - math.sqrt(max(1e-6, (3.0 * a + b) * (a + 3.0 * b))))


def _extract_1d_profile(mask: np.ndarray, height_cm: float) -> Dict[str, np.ndarray]:
    """Normalize a binary mask vertically from top head pixel to bottom foot pixel."""
    binary = mask > 127
    ys = np.where(np.any(binary, axis=1))[0]
    xs = np.where(np.any(binary, axis=0))[0]
    if len(ys) < 20 or len(xs) < 10:
        raise ValueError("Silhouette foreground too small or missing.")

    y_min, y_max = int(ys[0]), int(ys[-1])
    h_px = max(1, y_max - y_min + 1)
    cm_per_px = float(height_cm) / float(h_px)

    # Median horizontal center over torso/hip zone (20%..60%)
    y_t0 = y_min + int(0.20 * h_px)
    y_t1 = y_min + int(0.60 * h_px)
    torso_cols = np.where(binary[y_t0:y_t1])[1]
    center_x = float(np.median(torso_cols)) if len(torso_cols) else float((xs[0] + xs[-1]) * 0.5)

    span_cm = np.zeros(NUM_SLICES, dtype=np.float32)
    core_cm = np.zeros(NUM_SLICES, dtype=np.float32)
    mass_cm = np.zeros(NUM_SLICES, dtype=np.float32)

    edges = np.linspace(y_min, y_max, NUM_SLICES, dtype=int)
    for i, r in enumerate(edges):
        row = binary[r]
        sp, co = _largest_center_run_width(row, center_x)
        span_cm[i] = sp * cm_per_px
        core_cm[i] = co * cm_per_px
        mass_cm[i] = float(np.count_nonzero(row)) * cm_per_px

    area_cm2 = float(np.count_nonzero(binary[y_min : y_max + 1])) * (cm_per_px ** 2)
    return {
        "span_cm": span_cm,
        "core_cm": core_cm,
        "mass_cm": mass_cm,
        "area_cm2": np.array([area_cm2], dtype=np.float32),
        "crotch_frac": np.array([_estimate_crotch_fraction(binary[y_min : y_max + 1], center_x)], dtype=np.float32),
    }


def _estimate_crotch_fraction(crop_bin: np.ndarray, center_x: float) -> float:
    """Estimate vertical fraction where single torso splits into two separated legs."""
    h, w = crop_bin.shape
    cx = int(round(center_x))
    cx_lo = max(0, cx - max(2, w // 40))
    cx_hi = min(w, cx + max(2, w // 40) + 1)
    y_start = int(0.38 * h)
    y_end = int(0.65 * h)
    for y in range(y_start, y_end):
        row = crop_bin[y]
        has_left = np.any(row[:cx_lo])
        has_right = np.any(row[cx_hi:])
        center_empty = not np.any(row[cx_lo:cx_hi])
        if has_left and has_right and center_empty:
            return float(y) / float(h)
    return 0.49


def extract_features_from_masks(
    front_mask: np.ndarray,
    side_mask: np.ndarray,
    height_cm: float,
) -> np.ndarray:
    """Extract fixed-length anthropometric & multi-view contour feature vector."""
    fp = _extract_1d_profile(front_mask, height_cm)
    sp = _extract_1d_profile(side_mask, height_cm)

    f_span = fp["span_cm"]
    f_core = fp["core_cm"]
    f_mass = fp["mass_cm"]
    s_core = sp["core_cm"]
    s_mass = sp["mass_cm"]

    ell_core = np.array([_ellipse_perimeter(float(f_core[i]), float(s_core[i])) for i in range(NUM_SLICES)], dtype=np.float32)
    ell_mass = np.array([_ellipse_perimeter(float(f_mass[i]), float(s_mass[i])) for i in range(NUM_SLICES)], dtype=np.float32)

    # Anatomical landmarks & cross-sectional proxies
    slice_h = float(height_cm) / float(NUM_SLICES)
    vol_proxy_cm3 = float(np.sum(np.pi * (f_mass * 0.5) * (s_mass * 0.5) * slice_h))
    vol_core_cm3 = float(np.sum(np.pi * (f_core * 0.5) * (s_core * 0.5) * slice_h))

    # Regional features
    neck_ell = float(np.min(ell_core[4:8]))
    shoulder_span = float(np.percentile(f_span[7:11], 90))
    chest_ell = float(np.max(ell_core[10:15]))
    chest_mass_ell = float(np.max(ell_mass[10:15]))
    waist_ell = float(np.min(ell_core[15:22]))
    waist_mass_ell = float(np.min(ell_mass[15:22]))
    hip_ell = float(np.max(ell_core[21:27]))
    hip_mass_ell = float(np.max(ell_mass[21:27]))
    thigh_w = float(np.max(f_core[26:32]))
    thigh_d = float(np.max(s_core[26:32]))
    calf_w = float(np.max(f_core[34:41]))
    calf_d = float(np.max(s_core[34:41]))
    ankle_w = float(np.min(f_core[42:46]))
    ankle_d = float(np.min(s_core[42:46]))

    crotch_frac = float(fp["crotch_frac"][0])
    leg_len_px_cm = float(height_cm) * (1.0 - crotch_frac)
    shoulder_to_crotch_cm = float(height_cm) * max(0.15, crotch_frac - 0.16)
    arm_span_excess = float(np.max(f_span[12:24] - f_core[12:24]))

    ratios = np.array([
        float(height_cm),
        float(fp["area_cm2"][0]),
        float(sp["area_cm2"][0]),
        vol_proxy_cm3 / 1000.0,
        vol_core_cm3 / 1000.0,
        neck_ell,
        shoulder_span,
        chest_ell,
        chest_mass_ell,
        waist_ell,
        waist_mass_ell,
        hip_ell,
        hip_mass_ell,
        _ellipse_perimeter(thigh_w, thigh_d),
        _ellipse_perimeter(calf_w, calf_d),
        _ellipse_perimeter(ankle_w, ankle_d),
        leg_len_px_cm,
        shoulder_to_crotch_cm,
        arm_span_excess,
        chest_ell / max(waist_ell, 1.0),
        hip_ell / max(waist_ell, 1.0),
        float(fp["area_cm2"][0]) / max(float(height_cm), 1.0),
    ], dtype=np.float32)

    return np.concatenate([f_core, s_core, f_mass, s_mass, f_span, ell_core, ratios])


def validate_rgb_photo_quality(image_bgr: np.ndarray, label: str) -> List[str]:
    """Check resolution, sharpness (Laplacian blur), brightness and framing."""
    warnings: List[str] = []
    if image_bgr is None or image_bgr.size == 0:
        return [f"{label}: unable to decode image"]
    h, w = image_bgr.shape[:2]
    if min(h, w) < 360:
        warnings.add(f"{label} resolution is low ({w}x{h}); capture full-frame higher resolution.") if hasattr(warnings, "add") else warnings.append(f"{label} resolution is low ({w}x{h}); capture full-frame higher resolution.")
    gray = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2GRAY)
    blur_var = float(cv2.Laplacian(gray, cv2.CV_64F).var())
    if blur_var < 35.0:
        warnings.append(f"{label} appears blurry (sharpness {blur_var:.1f} < 35); hold camera steady.")
    mean_luma = float(np.mean(gray))
    if mean_luma < 45.0:
        warnings.append(f"{label} is too dark (brightness {mean_luma:.0f}); improve room lighting.")
    elif mean_luma > 230.0:
        warnings.append(f"{label} is overexposed (brightness {mean_luma:.0f}); avoid direct backlight.")
    return warnings


def segment_person_mask_from_rgb(image_bgr: np.ndarray) -> np.ndarray:
    """Extract foreground human silhouette mask from RGB camera frame via GrabCut."""
    h, w = image_bgr.shape[:2]
    scale = min(1.0, 480.0 / max(h, w))
    resized = cv2.resize(image_bgr, (max(64, int(w * scale)), max(64, int(h * scale))))
    rh, rw = resized.shape[:2]

    mask = np.zeros((rh, rw), np.uint8)
    bgd_model = np.zeros((1, 65), np.float64)
    fgd_model = np.zeros((1, 65), np.float64)
    rect = (int(rw * 0.12), int(rh * 0.04), max(10, int(rw * 0.76)), max(10, int(rh * 0.92)))
    cv2.grabCut(resized, mask, rect, bgd_model, fgd_model, 4, cv2.GC_INIT_WITH_RECT)
    fg = np.where((mask == cv2.GC_FGD) | (mask == cv2.GC_PR_FGD), 255, 0).astype(np.uint8)

    # Keep largest connected foreground component
    num_labels, labels, stats, _ = cv2.connectedComponentsWithStats(fg, connectivity=8)
    if num_labels > 1:
        largest_idx = 1 + int(np.argmax(stats[1:, cv2.CC_STAT_AREA]))
        fg = np.where(labels == largest_idx, 255, 0).astype(np.uint8)
    kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (5, 5))
    fg = cv2.morphologyEx(fg, cv2.MORPH_CLOSE, kernel)
    return fg
