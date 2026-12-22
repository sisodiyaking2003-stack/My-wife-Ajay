# DHANNO AI implementation status

## What is connected

- The Android application remains `com.ajaysisodiya.dhannoai` (namespace `com.example`); `com.dhanno.assistant` is the existing compatibility bridge. Changing the application ID would prevent Play/Android from treating updates as the same installed app.
- The signed-in Android path uses the existing Firebase AI Logic repository. Local-only mode runs supported deterministic/offline commands and now reports cloud AI as unconfigured instead of returning sample answers.
- The optional Node backend calls the Gemini `generateContent` API server-side. Configure `GEMINI_API_KEY` and optionally `GEMINI_MODEL`; failures and missing configuration are explicit errors. API keys are sent in the HTTPS request header and are never included in the URL or application package.
- The backend requires a bearer token on protected routes. Production refuses to start unless `API_AUTH_TOKEN` is at least 32 characters. Health remains intentionally public and contains configuration status only.
- Private Android memories now remain in process memory, can be explicitly cleared, are not written to Room or included in standard exports, and are not submitted for sync. If a previously public record is made private, only an ID-only deletion request is queued so an existing cloud copy can be removed. Database migration 2→3 securely deletes legacy private Room records and their pending upserts.
- Android Auto Backup, cloud backup, and device transfer exclude the entire database domain, which contains user memory and other local records.

## Not complete or not verified

- The Android application does not yet call the Node Gemini endpoint. The signed-in Firebase AI Logic path and the server-side Gemini endpoint are separate integrations; backend URL/token provisioning and an Android client contract are still required.
- Backend Gemini integration currently supports text generation only. Provider-native streaming, image input, search grounding, and media generation are not implemented by that endpoint.
- Live screen capture/OCR/vision, an overlay, full phone automation, custom voice, creative generation, live market data, and encrypted cross-device backup are not complete end-to-end integrations. Android screen capture and accessibility are opt-in OS services, not evidence that these workflows have been tested.
- A production release signing key is not present in the repository or environment. Release signing credentials must be supplied through protected environment variables.

## Build and artifact workflow

`.github/workflows/android-build.yml` installs JDK and Android SDK platform 37, runs Android unit tests and debug assembly, builds/tests the backend, then uploads the debug APK and a clean source archive as a 14-day GitHub Actions artifact. An artifact download link exists only after a successful workflow run.

The Android build could not be verified in the current environment because DNS/network access to Google Maven is unavailable and no Android SDK is installed. Do not treat the workflow or local source archive as a built APK.

## हिंदी स्थिति

- Backend Gemini integration वास्तविक Google `generateContent` endpoint को server-side कॉल करती है; वैध `GEMINI_API_KEY` के बिना स्पष्ट configuration error देती है। इस session में केवल mocked provider tests चले—कोई live key उपलब्ध नहीं थी।
- Protected backend routes token न होने पर fail-closed हैं; production startup कम-से-कम 32-character `API_AUTH_TOKEN` मांगता है।
- नई private memories process memory में रहती हैं, Room/sync payload में नहीं जातीं, और export में शामिल नहीं होतीं। Private mode समाप्त करने के लिए Memory स्क्रीन का **End Private Session and Forget Private Memories** बटन है।
- Android SDK/Google Maven नेटवर्क उपलब्ध न होने के कारण Android tests/APK नहीं बने। `.github/workflows/android-build.yml` configured है, लेकिन अभी GitHub Actions run/artifact link उपलब्ध नहीं है।
- Live screen OCR/vision, full phone automation, voice generation, creative media, market data और encrypted cross-device backup अभी end-to-end implemented/tested नहीं हैं।
