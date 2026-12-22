# DHANNO AI Master Brain — Security & Governance Policy

1. **Zero Hardcoded Secrets**: All API keys and tokens live in server-side `.env` or secret managers — never inside the Android APK.
2. **Hard Safety Locks**:
   - `REAL_MONEY_TRADING_ENABLED` defaults to `false` on both Android and backend. PostgreSQL CHECK constraint and Firestore rules enforce `mode = 'PAPER'`.
   - `SILENT_SELF_MODIFICATION_ALLOWED = false`. Improvement patches always require automated check + explicit owner approval.
3. **Human-in-the-Loop Approvals**: Consequential actions (`android.sensitive_action`, live trades, patch approvals) halt inside an explicit approval queue until owner decision.
4. **Role-Based Access Control (RBAC)**: `OWNER (100)` > `TRUSTED (50)` > `GUEST (10)`.
5. **Rate Limiting & Secret Redaction**: Sliding-window per-actor throttling (60 req/min default) and regex redaction of API keys/tokens before audit logging or outbound AI calls.
6. **Memory Privacy**: Private memories live only in the in-process Android session, are never written to Room or sync payloads, and are cleared with the private session (also on process death). A content-free remote-delete tombstone is queued when a previously public record is made private so a stale cloud copy can be removed. Android Auto Backup and device transfer exclude the Room database; private data is excluded from exports unless the user explicitly opts in.
7. **Append-Only Audit Integrity**: Room + PostgreSQL + reference Firestore rules record every tool call, approval decision, and auth denial.
8. **Android Permission Respect**: No broad storage permissions, no accessibility bypasses, no background mic/call execution without explicit OS permission & user consent.
9. **Backend Authentication**: Protected routes fail closed when `API_AUTH_TOKEN` is missing. Production startup rejects missing or shorter-than-32-character tokens. Store the token only in backend environment variables or a secret manager.
10. **Gemini**: `GEMINI_API_KEY` remains server-side. If absent or the provider fails, chat returns a configuration/provider error rather than simulated AI text.
