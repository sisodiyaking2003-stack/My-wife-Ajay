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
| **Gemini AI (Firebase AI Logic + App Check)** | `.../dhanno/firebase/FirebaseAiLogicRepository.kt` | Requires owner Firebase config, SHA-1 link & Google Sign-In |
| **Room Local Database (v2 + `MIGRATION_1_2`)** | `.../dhanno/memory/DhannoDatabase.kt` | Implemented |
| **Cloud Firestore Owner-Scoped Sync** | `.../dhanno/firebase/` + `firestore.rules` | Rules and tests included; Firebase credentials/emulator required to verify/deploy |
| **Future-Ready Expansion Center (8 Statuses)** | `.../dhanno/expansion/` + `.../ui/FutureExpansionScreen.kt` | Implemented |
| **Holographic AI Avatar + Voice (Hindi TTS)** | `.../dhanno/avatar/HolographicAvatar.kt` + `VoiceEngine` | Implemented (`RECORD_AUDIO` live mic pending new APK) |
| **Master Hub (Phone, Studio, API, Plugins, Security)** | `.../dhanno/ui/MasterHubScreen.kt` | Implemented |
| **Compatibility Bridge** | `app/src/main/java/com/dhanno/assistant/DhannoAssistantBridge.kt` | Implemented |
| **Optional Self-Hosted Node.js Backend** | `dhanno-brain-package/backend/` | Implemented (optional) |

---

## Quick Start

1. Open the project in Android Studio (AGP + Kotlin Compose + KSP).
2. Configure **Firebase** (see below) for sign-in/cloud AI; without Firebase credentials the app opens in local Room mode. Copy `dhanno-brain-package/backend/.env.example` → `.env` only when using the optional backend.
3. Run tests and build:
   ```bash
   ./gradlew :app:testDebugUnitTest :app:assembleDebug
   ```
4. Test Firestore security rules (with emulator; dependencies are pinned in the root package lock):
   ```bash
   npm ci
   npx firebase emulators:exec --config firebase.test.json --only firestore,storage --project demo-no-project "npm run test:firestore"
   ```

5. Backend production startup requires PostgreSQL `DATABASE_URL` and an `API_AUTH_TOKEN` of at least 32 characters. The official `@google/genai` SDK uses `GEMINI_API_KEY` only on the backend; see `dhanno-brain-package/backend/.env.example`.

---

## Firebase & Google Sign-In Setup

- The repository contains Firebase project/database identifiers, but no live project configuration was available for verification. Confirm these values in Firebase Console before enabling cloud features.
- The named Firestore DB ID is stored in `app/src/main/res/values/strings.xml` (`firestore_database_id`).
- Register your **Debug SHA-1** and **Release SHA-1 / SHA-256** under `com.ajaysisodiya.dhannoai` in Firebase Console → Project Settings → Your apps.
- Download the updated `google-services.json` and place it at `app/google-services.json`.
- Deploy security rules after editing:
  ```bash
  firebase deploy --only firestore:rules
  ```
- Without Google Sign-In / SHA-1, the app automatically operates safely in **Local Room Mode** with zero unauthorized Firestore queries.

---

## API Configuration Template

- **Client-side Gemini:** Uses **Firebase AI Logic** + **App Check** — **no `GEMINI_API_KEY` is required in the APK**.
- **External / Backend-only APIs** (store inside `dhanno-brain-package/backend/.env` or AI Studio Secrets — never in Git):
  - `SEARCH_API_KEY` / `SEARCH_API_BASE_URL` (Live Web Search)
  - `MAPS_API_KEY` (Google Maps proxy)
  - `IMAGE_API_KEY` / Firebase Blaze (Runtime Image Generation)
  - `VIDEO_API_KEY` (Backend Video Rendering)
  - `BROKER_API_KEY` (Keep disabled — live trading hard-locked OFF)

---

## Backup, Restore & Migrations

- **Room DB (`dhanno_master_brain.db`):** Uses explicit backward-compatible migrations (`MIGRATION_1_2` adds `future_features` without deleting v1 memories or trade logs).
- **Backup Export:** Open **Memory → Export JSON** or **Master Hub → Security & Repair → Export Backup**. Private memories (`isPrivate = true`) are always excluded from exports and cloud sync.
- **Cloud Sync:** Owner-scoped under `/users/{uid}/memories`, `/users/{uid}/tradeJournal`, `/users/{uid}/auditLogs` (append-only), and `/users/{uid}/futureFeatures`.
- **Cloud backups:** Firebase Storage is not implemented yet; `storage.rules` denies all access until a consent-based backup flow and its tests exist.

---

## Safety Locks

- `REAL_MONEY_TRADING_ENABLED = false` (paper trading only)
- `SILENT_SELF_MODIFICATION_ALLOWED = false` (owner approval required)
- `REQUIRE_OWNER_APPROVAL_FOR_CONSEQUENTIAL_ACTIONS = true`
- Raw API keys (`AIza...`, `sk-...`) are rejected by `FutureFeatureRegistry.configure()` and redacted by `SecurityEngine.redactSecrets()`.

See [`SECURITY.md`](SECURITY.md) and [`GITHUB_RELEASE_GUIDE.md`](GITHUB_RELEASE_GUIDE.md) for full details.
