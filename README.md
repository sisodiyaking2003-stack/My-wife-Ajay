# DHANNO AI — Master Brain (Android & Modular Expansion Platform)

**Owner:** Ajay Sisodiya (`अजय सिसोदिया`)  
**Package / Application ID:** `com.ajaysisodiya.dhannoai` (namespace `com.example`, compatibility bridge `com.dhanno.assistant`)  
**Primary Language:** Hindi (`hi-IN`) | **Secondary:** English (`en-IN`)

> **Personality Boundary:** The owner's real wife (`धन कवर`) remains a separate real person. DHANNO AI is a warm, respectful digital AI companion — never a replacement for real human relationships.

---

## Architecture Overview

| Layer | Location | Status |
|---|---|---|
| **Master Brain Core (21 Modules)** | `app/src/main/java/com/example/dhanno/` | Implemented |
| **12 Specialized Agents + Blackboard** | `.../dhanno/agents/` | Implemented |
| **Gemini AI (Firebase AI Logic + App Check)** | `.../dhanno/firebase/FirebaseAiLogicRepository.kt` | Live (after SHA-1 link & Google Sign-In) |
| **Room Local Database (v2 + `MIGRATION_1_2`)** | `.../dhanno/memory/DhannoDatabase.kt` | Implemented |
| **Cloud Firestore Owner-Scoped Sync** | `.../dhanno/firebase/` + `firestore.rules` | Deployed (`5/5` rules tests passing) |
| **Future-Ready Expansion Center (8 Statuses)** | `.../dhanno/expansion/` + `.../ui/FutureExpansionScreen.kt` | Implemented |
| **Holographic AI Avatar + Voice (Hindi TTS)** | `.../dhanno/avatar/HolographicAvatar.kt` + `VoiceEngine` | Implemented (`RECORD_AUDIO` live mic pending new APK) |
| **Master Hub (Phone, Studio, API, Plugins, Security)** | `.../dhanno/ui/MasterHubScreen.kt` | Implemented |
| **Compatibility Bridge** | `app/src/main/java/com/dhanno/assistant/DhannoAssistantBridge.kt` | Implemented |
| **Optional Self-Hosted Node.js Backend** | `dhanno-brain-package/backend/` | Implemented (optional) |

---

## Quick Start

1. Open the project in Android Studio (AGP + Kotlin Compose + KSP).
2. Configure **Firebase** (see below) and copy `.env.example` → `.env` only if using optional external services.
3. Run tests and build:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```
   GitHub Actions also installs the Android SDK, runs Android/backend checks, and uploads a Debug APK and clean source ZIP after a successful run.
4. Test Firestore security rules (with emulator):
   ```bash
   firebase emulators:exec --only firestore --project demo-no-project "node --test firestore.test.js"
   ```

---

## Firebase & Google Sign-In Setup

- Project ID: `gen-lang-client-0306229278`
- Named Firestore DB ID: defined in `app/src/main/res/values/strings.xml` (`firestore_database_id`).
- Register your **Debug SHA-1** and **Release SHA-1 / SHA-256** under `com.ajaysisodiya.dhannoai` in Firebase Console → Project Settings → Your apps.
- Download the updated `google-services.json` and place it at `app/google-services.json`.
- Deploy security rules after editing:
  ```bash
  firebase deploy --only firestore:rules
  ```
- Without Google Sign-In / SHA-1, the app automatically operates safely in **Local Room Mode** with zero unauthorized Firestore queries.
- Local-only mode reports cloud AI as unconfigured instead of returning generated sample answers.

---

## API Configuration Template

- **Client-side Gemini:** Uses **Firebase AI Logic** + **App Check** — **no `GEMINI_API_KEY` is required in the APK**.
- **External / Backend-only APIs** (store inside `dhanno-brain-package/backend/.env` or AI Studio Secrets — never in Git):
  - `API_AUTH_TOKEN` (required in production; at least 32 characters)
  - `GEMINI_API_KEY` (server-side Gemini; optional `GEMINI_MODEL`, default `gemini-2.5-flash`)
  - `SEARCH_API_KEY` / `SEARCH_API_BASE_URL` (Live Web Search)
  - `MAPS_API_KEY` (Google Maps proxy)
  - `IMAGE_API_KEY` / Firebase Blaze (Runtime Image Generation)
  - `VIDEO_API_KEY` (Backend Video Rendering)
  - `BROKER_API_KEY` (Keep disabled — live trading hard-locked OFF)

---

## Backup, Restore & Migrations

- **Room DB (`dhanno_master_brain.db`):** Uses explicit migrations through v3; the v2→v3 migration securely removes legacy private records and their pending upserts.
- **Backup Export:** Open **Memory → Export JSON** or **Master Hub → Security & Repair → Export Backup**. Private memories (`isPrivate = true`) are always excluded from exports and cloud sync.
- **Private session:** New private memories live only in process memory; use **End Private Session and Forget Private Memories** to clear them. The Room database is excluded from cloud and device-transfer backup rules.
- **Cloud Sync:** Owner-scoped under `/users/{uid}/memories`, `/users/{uid}/tradeJournal`, `/users/{uid}/auditLogs` (append-only), and `/users/{uid}/futureFeatures`.

---

## Safety Locks

- `REAL_MONEY_TRADING_ENABLED = false` (paper trading only)
- `SILENT_SELF_MODIFICATION_ALLOWED = false` (owner approval required)
- `REQUIRE_OWNER_APPROVAL_FOR_CONSEQUENTIAL_ACTIONS = true`
- Raw API keys (`AIza...`, `sk-...`) are rejected by `FutureFeatureRegistry.configure()` and redacted by `SecurityEngine.redactSecrets()`.

See [`SECURITY.md`](SECURITY.md) and [`GITHUB_RELEASE_GUIDE.md`](GITHUB_RELEASE_GUIDE.md) for full details.
See [`dhanno-brain-package/docs/IMPLEMENTATION_STATUS.md`](dhanno-brain-package/docs/IMPLEMENTATION_STATUS.md) for verified integrations, limitations, and artifact status.
