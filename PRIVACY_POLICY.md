# Privacy Policy — Find My Voice Pro (أين هاتفي؟)

**Effective Date:** 2026-12-08

Find My Voice Pro is designed with a local-first, zero-plaintext-recovery privacy architecture.

## 1. Microphone & Voice Data
- Microphone audio (`RECORD_AUDIO`) is used solely on your device to detect your chosen wake word offline via MFCC + Dynamic Time Warping (`AcousticKeywordEngine`).
- Raw microphone audio is **never** sent to cloud servers, analytics providers, or third-party speech recognition services.
- Wake-word templates (mathematical MFCC summaries), custom voice replies, and the selected custom ringtone file reference remain on your device. Custom ringtone audio is played locally and is not uploaded.

## 2. Recovery Code Security
- Each device generates a random cryptographic Recovery Code encrypted locally with Android Keystore AES-256-GCM.
- Only salted PBKDF2-HMAC-SHA256 verifiers and SHA-256 lookup digests are stored in Firebase Firestore when you sign in with a username and password to enable Remote Recovery. Your plaintext Recovery Code is never stored on the server.
- You may revoke and rotate your Recovery Code at any time from the **Phone Identity Card** screen, which immediately revokes access from all previously linked helper devices.

## 3. Account & Remote Recovery Authentication
- Remote Recovery uses a username and password managed by Firebase Authentication.
- The app does not ask for a real email address. To use Firebase Email/Password Authentication, the username is mapped internally to a synthetic, non-contact email identifier.
- Passwords are handled by Firebase Authentication and are not stored in Firestore or in the app's local preferences. There is no email-based password reset for these username-only accounts; users must keep their password safe.
- The Firebase user ID scopes each user's cloud recovery data.

## 4. Location Data & Background Services
- Location tracking (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`) is **disabled by default** and activates only when you explicitly turn on Remote Location Sharing.
- When enabled, periodic location fixes are transmitted over HTTPS to your protected Firestore device record so you can view the current or last known location on your lost phone.
- If the device loses internet connectivity, the latest location fix is cached locally and marked as "Last Known Location" without fabricating live updates.

## 5. Permissions Summary
- `RECORD_AUDIO` / `FOREGROUND_SERVICE_MICROPHONE`: Offline wake-word detection while listening mode is active.
- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` / `FOREGROUND_SERVICE_LOCATION`: Optional remote recovery location updates.
- `CAMERA`: Optional QR code scanning when linking a lost device.
- `POST_NOTIFICATIONS`: Persistent foreground service notification with a 1-tap Stop action.

## 6. Data Retention & Deletion
- You can clear local alert history, delete local voice templates, unlink a device from Firebase Firestore, or sign out of your Firebase account at any time within the app.
