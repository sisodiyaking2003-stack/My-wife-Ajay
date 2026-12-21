# DHANNO AI — Security & Privacy Policy

1. **Zero Exposed Secrets:** Never commit `.env`, `*.jks`, `*.keystore`, `debug.keystore.base64`, service-account JSONs, or raw API keys. Store backend keys strictly in environment variables / Secrets Manager.
2. **Firebase Security Rules:** `firestore.rules` uses a global default-deny (`match /{document=**} { allow read, write: if false; }`), strict owner isolation (`request.auth.uid == userId`), immutable `createdAt`/`userId`, append-only `auditLogs`, PAPER-only `tradeJournal`, and `(!data.safetyLocked || data.enabled == false)` on `futureFeatures`.
3. **Authentication:** Google Sign-In via Android `CredentialManager` only. Anonymous auth (`signInAnonymously`) and email/password auth are prohibited.
4. **Local Privacy:** Memories marked `isPrivate = true` are strictly excluded from JSON backup exports and Cloud Firestore sync.
5. **Human-in-the-Loop Controls:** Calls, SMS, payments, live trades, and sensitive device actions are blocked unless explicitly approved and permitted by Android OS settings.
6. **Hard-Locked Safety Constants:** `REAL_MONEY_TRADING_ENABLED = false` and `SILENT_SELF_MODIFICATION_ALLOWED = false`.
7. **Vulnerability Reporting / Rotation:** If a key is accidentally leaked, rotate it immediately in Google Cloud / Firebase Console and purge it from Git history.
