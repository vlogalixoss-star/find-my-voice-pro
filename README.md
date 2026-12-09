# Find My Voice Pro – أين هاتفي؟

Native Kotlin + Jetpack Compose + Material 3 (Premium Glassmorphism) Android application for offline wake-word phone finding, offline spoken/ringtone response playback, Phone Recovery Identity Card + QR/PDF generation, and secure remote recovery.

---

## Core Architecture

1. **100% Offline Acoustic Keyword Spotting (No `SpeechRecognizer`)**
   - `com.example.core.audio.AcousticKeywordEngine`: Pure-Kotlin DSP pipeline reading 16 kHz 16-bit PCM via `AudioRecord` (`VOICE_RECOGNITION` source).
   - Computes pre-emphasis, Hamming window, 512-point Radix-2 FFT, 26-band Mel Filterbank, 13 MFCCs, Cepstral Mean Normalization (CMN), adaptive noise-floor VAD, and normalized DTW matching against locally enrolled voice samples stored in Room (`WakeWordTemplateEntity`).
   - All audio stays on-device; zero audio frames ever leave the phone.
   - `VoiceListeningService` runs as an Android 14+ `foregroundServiceType="microphone"` service with a persistent notification and instant Stop button.

2. **Bundled Offline Audio Responses**
   - Raw assets in `app/src/main/res/raw/`:
     - `voice_male_here.ogg` (Offline spoken response)
     - `voice_female_here.ogg` (Offline spoken response)
     - `ringtone_beacon_pulse.ogg`, `ringtone_chime_alert.ogg`, `ringtone_radar_sonar.ogg`
   - Optional user-recorded local response (`VoiceMode.CUSTOM`).
   - Continuous alarm-stream playback (`USAGE_ALARM`) + vibration until manually stopped.

3. **Phone Identity Card & Zero-Plaintext Recovery Code**
   - Generates a unique Device ID (`DEV-...`) and 60-bit Base32 cryptographic Recovery Code (`FVM-XXXX-XXXX-XXXX`) encrypted locally via Android Keystore AES-256-GCM (`KeystoreVault`).
   - Only SHA-256 lookup keys + PBKDF2-HMAC-SHA256 salted verifiers are stored in Firebase Firestore (`recovery_links/{lookupKey}`).
   - Masked by default on `RecoveryCardScreen` with confirmation dialogs for reveal, share, and rotation/revocation.
   - Generates high-resolution QR codes (ZXing), A4 + wallet-size cut-out PDFs (`PdfDocument`), SAF Save PDF, `PrintManager` print adapter, and `FileProvider` share intents.

4. **Remote Recovery & GPS Control Panel (`RecoverPhoneScreen`, `MapScreen`, `DeviceDetailsScreen`)**
   - Local voice finding requires **no sign-in**.
   - Remote recovery requires a username and password account through Firebase Email/Password Authentication. The username is mapped internally to a non-contact synthetic email; the app does not ask the user for an email address.
   - Firebase Console setup: enable **Authentication → Sign-in method → Email/Password** before using username registration/login. The synthetic address is internal only; there is no email-based password reset.
   - Rate-limited verification (max 5 failed attempts -> 15-minute lockout).
   - Interactive OpenStreetMap (`osmdroid`) map view + `geo:` Intent to open in external Maps apps.
   - Handles offline intervals transparently (`ONLINE` vs `LAST KNOWN LOCATION`, queued offline GPS fixes in Room `CachedLocationEntity` flushed on reconnect).
   - Remote alert commands (`PLAY_MALE`, `PLAY_FEMALE`, `PLAY_RINGTONE`, `STOP`) listened to by `LocationRecoveryService` (`foregroundServiceType="location"`).

---

## Secrets, API Keys & Optional Configuration

Manage keys via **AI Studio Secrets** (or `.env` locally; never commit `.env`):

| Variable | Purpose | Default |
|---|---|---|
| `ADMOB_ENABLED` | Enable optional AdMob banner/interstitial (never shown during active listening/alerting) | `true` (with Google Test IDs) |
| `ADMOB_BANNER_ID` | AdMob Banner Unit ID | Google Test Banner ID |
| `ADMOB_INTERSTITIAL_ID` | AdMob Interstitial Unit ID | Google Test Interstitial ID |
| `MAPS_API_KEY` | Optional Google Maps SDK key if switching map renderer from OSMDroid | Empty (OSMDroid active by default) |

---

## Build, Test & Release Instructions

### 1. Run Unit & Robolectric Tests
```bash
./gradlew :app:testDebugUnitTest
```

### 2. Run Firestore Security Rules Tests
Start the local emulator (`firebase.json` configures port `8085` and the project's named Firestore database) and run:
```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

### 3. Build Release APK / Google Play AAB
Ensure signing credentials are provided via environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) before running:
```bash
./gradlew :app:bundleRelease
```
The signed `.aab` will be output to `app/build/outputs/bundle/release/app-release.aab`.

---

## Google Play Data Safety Summary

- **Audio**: Processed transiently in RAM strictly on-device for offline keyword spotting; never uploaded or shared with third parties.
- **Location**: Approximate/Precise location is collected **only** if the user explicitly enables Remote Location Sharing in Privacy & Security, encrypted in transit to Firebase Firestore, and accessible solely by accounts verified with the user's secret Recovery Code.
- **Personal Identifiers / Auth**: Firebase user UID is used to scope cloud recovery data. Users register with a username and password; no email address is requested.
- **Account & Data Deletion**: Users can unlink/delete cloud device records directly inside `DeviceDetailsScreen` ("Unlink & Delete") and clear local history inside `AlertHistoryScreen`.
