# DHANNO AI Master Brain — Security & Governance Policy

1. **Zero Hardcoded Secrets**: All API keys and tokens live in server-side `.env` or secret managers — never inside the Android APK.
2. **Hard Safety Locks**:
   - `REAL_MONEY_TRADING_ENABLED` defaults to `false` on both Android and backend. PostgreSQL CHECK constraint and Firestore rules enforce `mode = 'PAPER'`.
   - `SILENT_SELF_MODIFICATION_ALLOWED = false`. Improvement patches always require automated check + explicit owner approval.
3. **Human-in-the-Loop Approvals**: Consequential actions (`android.sensitive_action`, live trades, patch approvals) halt inside an explicit approval queue until owner decision.
4. **Role-Based Access Control (RBAC)**: `OWNER (100)` > `TRUSTED (50)` > `GUEST (10)`.
5. **Rate Limiting & Secret Redaction**: Sliding-window per-actor throttling (60 req/min default) and regex redaction of API keys/tokens before audit logging or outbound AI calls.
6. **Memory Privacy**: Entries marked `isPrivate = true` are excluded from cloud sync payloads, backup exports (by default), and Firestore security rules reject `isPrivate == true` writes.
7. **Append-Only Audit Integrity**: Room + PostgreSQL + reference Firestore rules record every tool call, approval decision, and auth denial.
8. **Android Permission Respect**: No broad storage permissions, no accessibility bypasses, no background mic/call execution without explicit OS permission & user consent.
