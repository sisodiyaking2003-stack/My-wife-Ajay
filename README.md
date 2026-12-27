# DHANNO AI — Master Brain (Android & Modular Expansion Platform)

**Owner:** Ajay Sisodiya (`अजय सिसोदिया`)  
**Package / Application ID:** `com.ajaysisodiya.dhannoai` (**do not change**)  
**Android namespace:** `com.example`  
**Primary language:** Hindi (`hi-IN`) | **Secondary:** English (`en-IN`)

> **Personality boundary:** DHANNO AI is a digital AI companion. It does not replace real people or relationships.

## 1. Canonical project and branches

- Canonical repository: https://github.com/sisodiyaking2003-stack/My-wife-Ajay
- Main development branch: `feature/hindi-voice-input-2026-12-27`
- Recovery branch: `backup/recovery-2026-12-27`
- Pull request #3 targets `main`. Do not merge it or change `main` without the owner's explicit approval.
- Keep the existing folder structure, Gradle wrapper, package/application ID and working features intact.

## 2. Open the existing project in Android Studio

1. Install Android Studio on the computer.
2. Make sure Git is installed and sign in to GitHub from Android Studio (Settings → Version Control → GitHub) or use a GitHub credential manager.
3. Clone the repository and check out the development branch:

   ```bash
   git clone https://github.com/sisodiyaking2003-stack/My-wife-Ajay.git
   cd My-wife-Ajay
   git switch feature/hindi-voice-input-2026-12-27
   ```

4. In Android Studio choose **File → Open**, select the cloned `My-wife-Ajay` root folder (the folder containing `settings.gradle.kts`), and allow Gradle Sync to finish.
5. Use the Gradle JDK configured for the project/workflow (JDK 21). Install Android SDK Platform 36 when Android Studio requests it.
6. Do not open only the `app` subfolder; open the repository root so the wrapper and project settings are used.

## 3. GitHub connection and safe development workflow

Check the current branch and working tree before editing:

```bash
git status
git branch --show-current
git switch feature/hindi-voice-input-2026-12-27
git pull --ff-only origin feature/hindi-voice-input-2026-12-27
```

After making and reviewing changes:

```bash
git status
git diff --check
git diff
git add <reviewed-files>
git commit -m "Describe the change"
git push origin feature/hindi-voice-input-2026-12-27
```

Never commit secrets, signing keys, private user data, local databases, or generated build output. Keep credentials in local ignored files or GitHub Actions secrets. Do not force-push. Do not merge PR #3 or push to `main` without explicit owner approval.

## 4. Build, test and get the APK

From the repository root:

```bash
./gradlew --no-daemon :app:testDebugUnitTest
./gradlew --no-daemon :app:assembleDebug
```

On Windows PowerShell use `gradlew.bat` instead of `./gradlew`.

The local debug APK is generated at:

```
app/build/outputs/apk/debug/app-debug.apk
```

The GitHub Actions workflow runs the debug build and unit tests and uploads:
- `dhanno-ai-debug-apk`
- `dhanno-ai-unit-test-report`

To download: open the repository → **Actions** → select the successful **Android build** run for the development branch → download the APK artifact. Extract the ZIP to get `app-debug.apk`. Download the test report artifact separately. Artifacts expire according to the retention date shown by GitHub Actions; download and store important builds before expiry.

A green workflow is evidence that its configured build and tests passed. It is not a substitute for installing and manually testing the APK on a physical device.

## 5. Android configuration and permissions

- Current configured `minSdk`: 24; `targetSdk`: 36; `compileSdk`: 36.
- The application ID is `com.ajaysisodiya.dhannoai`. Keep it unchanged to preserve app identity and update compatibility.
- Hindi voice input requests `RECORD_AUDIO` at runtime. The microphone hardware feature is optional. If permission is denied or speech recognition is unavailable, text input remains available.
- Voice recognition uses Hindi locale `hi-IN`; recognized text is placed in the input field and is not automatically sent.
- Accessibility and screen-capture capabilities require the Android system's explicit user consent/settings. Never bypass those prompts or silently capture the screen.
- Android version, OEM battery restrictions, installed speech recognition provider, language pack availability and microphone hardware can affect device behavior. Verify on the target physical phone; emulator/build success alone cannot certify OEM compatibility.

## 6. Firebase and optional backend setup

- Firebase app registration must use application ID `com.ajaysisodiya.dhannoai`.
- Register the appropriate debug/release signing certificate fingerprints in Firebase Console. Place the matching `google-services.json` in `app/google-services.json` locally; do not commit private configuration unless it is explicitly intended to be public.
- The repository includes `.env.example` templates. Copy them to local `.env` files only when using the corresponding optional services. Never commit `.env`, API keys, access tokens, signing passwords or private keys.
- Client-side Gemini access is configured through Firebase AI Logic/App Check; do not embed raw provider API keys in the APK.
- The optional Node.js backend and its setup/security notes are under `dhanno-brain-package/backend/` and `dhanno-brain-package/docs/`.

## 7. Backup and restore

### Recommended remote backup

Push committed work to the development branch and keep the named recovery branch. Before a risky change, create a dated backup branch from the current known-good commit:

```bash
git switch feature/hindi-voice-input-2026-12-27
git pull --ff-only origin feature/hindi-voice-input-2026-12-27
git branch backup/pre-change-YYYY-MM-DD
git push origin backup/pre-change-YYYY-MM-DD
```

Do not overwrite or delete `backup/recovery-2026-12-27` as part of routine work.

### Restore on another computer

```bash
git clone https://github.com/sisodiyaking2003-stack/My-wife-Ajay.git
cd My-wife-Ajay
git switch feature/hindi-voice-input-2026-12-27
```

To inspect or restore from the recovery branch, use `git switch backup/recovery-2026-12-27`. To restore a file from a known backup commit, inspect it first and then use `git restore --source=<commit-sha> -- <path>`; commit the reviewed restoration on the development branch. Do not reset or force-push shared branches.

### Local archive

For an offline source snapshot, create a ZIP from a clean, committed checkout. Keep private configuration, signing keys, local databases and credentials out of the archive. Store a separate secure backup of required credentials; Git history is not a secrets vault.

## 8. Feature roadmap and safety rules

Planned development areas:
- Hindi voice assistant and conversational AI
- AI chat and user-controlled personal memory
- Permission-based phone assistant
- Screen understanding with explicit consent
- Offline/online operation
- Backup and restore

Safety invariants:
- Real-money trading remains disabled; paper trading only.
- Consequential actions require owner approval.
- No permission bypass, hidden recording, or silent screen capture.
- No secrets or private data in source control.
- Preserve existing working functionality and the canonical project structure.

## 9. Current implementation notes

The repository contains Android app sources under `app/src/main`, unit tests under `app/src/test`, instrumentation tests under `app/src/androidTest`, Firebase configuration/rules, and the optional backend package. Review actual code and deployment state before describing a component as production-ready; a source module or UI label alone does not prove that a remote service is deployed or configured.

See [SECURITY.md](SECURITY.md), [GITHUB_RELEASE_GUIDE.md](GITHUB_RELEASE_GUIDE.md), and `dhanno-brain-package/docs/` for additional operational guidance.


## 10. Physical-device validation checklist (Android 13 / vivo V2055)

The CI runner builds and tests the project but does not certify microphone behavior on a physical vivo handset. Before treating voice input as device-validated, install the APK on the target phone and record the Android build number and Speech Services provider/version.

1. Install the debug APK and confirm the existing app updates without changing its application ID.
2. Open DHANNO AI and tap the microphone. Confirm Android displays the runtime microphone permission prompt.
3. Deny permission once: chat text entry and send must continue to work, and no recording should start.
4. Grant permission and tap the microphone again. Confirm the Hindi recognizer starts only after the tap.
5. Speak Hindi and verify the recognized words appear in the editable input field. Confirm nothing is sent automatically.
6. Tap Stop while listening. Confirm recognition is cancelled and no message is sent.
7. Test with the speech recognition provider disabled/unavailable or Hindi language data missing. Confirm a readable status message appears and typed chat remains usable.
8. Background the app or navigate away during recognition. Confirm the recognizer is cancelled/destroyed and the microphone indicator stops.
9. Repeat after reboot and after revoking microphone permission in Android Settings.
10. On Android 13 (API 33), confirm permission behavior and speech-provider availability. On vivo V2055, also check Settings → Apps → DHANNO AI → Permissions and the device's battery/background restrictions; do not disable OS protections or grant unrelated permissions to make voice input work.

Record the outcomes separately for: permission denied, permission granted, Hindi speech recognized, cancellation, unavailable recognizer, app background/lifecycle cleanup, and text-only fallback. This checklist is a manual acceptance test, not a claim that the handset has already been tested.
