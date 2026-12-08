# Privacy Policy — Find My Voice Pro (أين هاتفي؟)

**Effective Date:** 2026-12-08

Find My Voice Pro is designed with a local-first, zero-plaintext-recovery privacy architecture.

## 1. Microphone & Voice Data
- Microphone audio (`RECORD_AUDIO`) is used solely on your device to detect your chosen wake word offline via MFCC + Dynamic Time Warping (`AcousticKeywordEngine`).
- Raw microphone audio is **never** sent to cloud servers, analytics providers, or third-party speech recognition services.
- Wake-word templates (mathematical MFCC summaries) and custom voice replies remain strictly inside private app storage on your device.

## 2. Recovery Code Security
- Each device generates a random cryptographic Recovery Code encrypted locally with Android Keystore AES-256-GCM.
- Only salted PBKDF2-HMAC-SHA256 verifiers and SHA-256 lookup digests are stored in Firebase Firestore when you sign in with Google to enable Remote Recovery. Your plaintext Recovery Code is never stored on the server.
- You may revoke and rotate your Recovery Code at any time from the **Phone Identity Card** screen, which immediately revokes access from all previously linked helper devices.

## 3. Location Data & Background Services
- Location tracking (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`) is **disabled by default** and activates only when you explicitly turn on Remote Location Sharing.
- When enabled, periodic location fixes are transmitted over HTTPS to your protected Firestore device record so you can view the current or last known location on your lost phone.
- If the device loses internet connectivity, the latest location fix is cached locally and marked as "Last Known Location" without fabricating live updates.

## 4. Permissions Summary
- `RECORD_AUDIO` / `FOREGROUND_SERVICE_MICROPHONE`: Offline wake-word detection while listening mode is active.
- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` / `FOREGROUND_SERVICE_LOCATION`: Optional remote recovery location updates.
- `CAMERA`: Optional QR code scanning when linking a lost device.
- `POST_NOTIFICATIONS`: Persistent foreground service notification with a 1-tap Stop action.

## 5. Data Retention & Deletion
- You can clear local alert history, delete local voice templates, unlink a device from Firebase Firestore, or sign out of Google Auth at any time within the app.
