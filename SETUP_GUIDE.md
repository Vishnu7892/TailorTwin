# TailorTwin (`com.tailortwins.viste`) Setup & Run Guide

## 1. Connect Firebase (`Viste-App`)
1. Open the **Firebase Console** for project **Viste-App**.
2. Go to **Project Settings -> Your apps -> Android app (`com.tailortwins.viste`)** and download `google-services.json`.
3. Place the file at:
   `app/google-services.json`
   *(The Gradle script automatically activates the `com.google.gms.google-services` plugin as soon as `app/google-services.json` is present.)*
4. In Firebase Console -> **Authentication -> Sign-in method**, enable **Email/Password**.
5. In Firebase Console -> **Firestore Database -> Rules**, replace `allow read, write: if false;` with the contents of `firestore.rules` in this repository root and click **Publish**.

## 2. Run in Android Studio
1. Open the `TailorTwinShared` folder in Android Studio.
2. Click **Sync Project with Gradle Files** (after adding `app/google-services.json`).
3. Select an Android Emulator (API 24+) or physical Android phone (USB debugging enabled).
4. Click **Run (`app`)**.

## 3. Connect the FastAPI Pattern & Fabric Backend (Optional)
1. In `TailorTwinBackend/`, start the FastAPI server:
   ```bash
   uvicorn main:app --host 0.0.0.0 --port 8000
   ```
   *(Note: `TailorTwinBackend/firebase_key.json` currently targets `tailortwin-66f34`; replace it with a service account key from `Viste-App` if you also use the backend's `/measurements` Firestore route.)*
2. In the Android app **Dashboard**, tap the **Settings (gear)** icon:
   - On Android Emulator: keep `http://10.0.2.2:8000/`
   - On a physical phone (same Wi-Fi): enter `http://<YOUR_MAC_OR_PC_IP>:8000/`
3. Tap **Test /health** to verify connectivity, then open **Pattern & Fabric Studio** to calculate fabric metres, pattern dimensions, and printable PDF pattern sheets.
