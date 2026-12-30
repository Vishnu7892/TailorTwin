# TailorTwin — AI-Powered Smart Tailoring Marketplace (`com.tailortwins.viste`)

TailorTwin is a Kotlin Android application paired with a Python FastAPI + ML backend and shared Firebase (`viste-app-d0bd0`) project supporting completely separated **Customer**, **Tailor Studio**, and **Admin** portals.

## Key Modules
- **Dual-Portal Role Routing:** Independent dashboards and permissions for Customers and Tailors connected to a shared Cloud Firestore database (`firestore.rules`).
- **AI Body Measurement (`bodym-ridge-hgb-v1`):** CameraX front/side capture with MediaPipe Pose Landmarker validation and FastAPI anthropometric regression trained on Amazon BodyM (CC BY-NC 4.0). See [BODYM_EVALUATION_REPORT.md](TailorTwinBackend/ml_bodym/BODYM_EVALUATION_REPORT.md).
- **Marketplace & 10-Step Order Tracking:** Customer garment selection, tailor choice or atomic `TAKE ORDER` claiming, 10-step live timeline, delay reporting, and pre-dispatch delivery location pinning.
- **Two-Way In-App Chat & Notifications:** Real-time per-order chat (`conversations/{conversationId}/messages`) with `SENT` / `DELIVERED` / `READ` ticks, message replies, unread badges, and FCM routing.
- **Manual Payment Tracking & 4 A4 Branded PDFs:** Order Bill, Payment Receipt, Final Invoice, Measurement Report, Pending Balance Statement, and All-Status Bills PDF generator.

## Repository Structure
- `app/` — Kotlin Android Studio application (`com.tailortwins.viste`)
- `TailorTwinBackend/` — FastAPI server (`main.py`), payment/notification/studio/AI measurement routes, and `ml_bodym/` training & evaluation scripts (`bodym_model_v1.joblib`)
- `firestore.rules` — Role-scoped and participant-only Cloud Firestore security rules
- `SETUP_GUIDE.md` — Firebase Console, Android Studio, and FastAPI backend instructions
- [TailorTwinReport.pdf](TailorTwinReport.pdf) — Complete TailorTwin Project Report (VTU / DSATM)
- [tailortwin_research_paper.pdf](tailortwin_research_paper.pdf) — IEEE-format TailorTwin Research Paper ("TailorTwin: An AI-Assisted Mobile Application for Anthropometric Measurement and Digital Tailoring Management")
- [tailortwin.mp4](tailortwin.mp4) — TailorTwin Application Demo Video
- [TailorTwin.apk](TailorTwin.apk) — Installable Android APK (also available under [GitHub Releases v1.0.0](https://github.com/Vishnu7892/TailorTwin/releases/tag/v1.0.0))

## Quick Start
1. **Android Studio:** Open this repository root in Android Studio, ensure `app/google-services.json` is configured for your Firebase project, and build/run `:app:assembleDebug` (or download the prebuilt `TailorTwin.apk` from GitHub Releases `v1.0.0`).
2. **FastAPI + ML Backend:**
   ```bash
   cd TailorTwinBackend
   python3 -m venv .venv
   source .venv/bin/activate
   pip install -r requirements.txt
   uvicorn main:app --host 0.0.0.0 --port 8000
   ```
   *(Optional: run `python ml_bodym/download_bodym.py` to re-download the raw Amazon BodyM CC BY-NC 4.0 silhouette dataset if retraining; pre-trained `ml_bodym/artifacts/bodym_model_v1.joblib` is already included.)*
3. **Firebase Admin Routes (Optional):** Place your Firebase Admin service account JSON at `TailorTwinBackend/firebase_key.json` (git-ignored) before calling server-side Firestore/FCM endpoints.
