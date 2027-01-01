# DHANNO AI Master Brain — Installation & Deployment Guide

## 1. Prerequisites
- **Android Integration**: Android Studio Ladybug+, JDK 17+, Kotlin 2.x, Gradle 8.x/9.x.
- **Standalone Backend (Optional)**: Node.js 22+, PostgreSQL 15+, Docker.
- **Cloud AI & Sync (Optional)**: Firebase project with Firebase AI Logic, App Check, Google Sign-In, and Firestore.

## 2. Backend Local Setup
```bash
cd dhanno-brain-package/backend
cp .env.example .env
# Set API_AUTH_TOKEN (32+ random characters) and DATABASE_URL.
# Add GEMINI_API_KEY only on the backend host; never place it in the Android app.
npm ci
npm run build
npm start
```

## 3. Database Initialization & Migrations
```bash
psql "$DATABASE_URL" -f ../schemas/postgres_schema.sql
psql "$DATABASE_URL" -f ../migrations/001_initial_schema.sql
psql "$DATABASE_URL" -f ../migrations/002_goals_automation_versions.sql
psql "$DATABASE_URL" -f ../migrations/003_backend_state.sql
```

The backend creates the `dhanno_brain_state` table automatically at startup as well. In production it refuses to start without `DATABASE_URL` or a valid `API_AUTH_TOKEN`; development mode without a database uses the in-memory test store.

Gemini uses the official `@google/genai` SDK. Set `GEMINI_API_KEY` and optionally `GEMINI_MODEL` / `GEMINI_TIMEOUT_MS` on the server to enable live responses. When the key is absent, chat responses are explicitly labeled placeholders; API failures return an error instead of placeholder success.

## 4. Docker Deployment
```bash
docker build -t dhanno-brain:2.0.0 dhanno-brain-package/backend
docker run -d -p 8080:8080 --env-file dhanno-brain-package/backend/.env dhanno-brain:2.0.0
```

## 5. Backups & Rollback
```bash
# Backup (writes .sql.gz + .sha256 checksum)
DATABASE_URL="postgres://..." ./dhanno-brain-package/scripts/backup.sh ./backups

# Restore (requires explicit CONFIRM_RESTORE=YES)
DATABASE_URL="postgres://..." CONFIRM_RESTORE=YES ./dhanno-brain-package/scripts/restore.sh ./backups/<file>.sql.gz
```
For code rollback, `SelfImprovementEngine` stores version snapshots and requires explicit owner approval before any patch is accepted.
