# DHANNO AI Master Brain — Installation & Deployment Guide

## 1. Prerequisites
- **Android Integration**: Android Studio Ladybug+, JDK 17+, Kotlin 2.x, Gradle 8.x/9.x.
- **Standalone Backend (Optional)**: Node.js 20+, PostgreSQL 15+ (optional for persistent server storage), Docker.
- **Cloud AI & Sync (Optional)**: Firebase project with Firebase AI Logic, App Check, Google Sign-In, and Firestore.

## 2. Backend Local Setup
```bash
cd dhanno-brain-package/backend
cp .env.example .env
# Edit .env with your private API_AUTH_TOKEN, DATABASE_URL, GEMINI_API_KEY (server-side only), etc.
npm install
npm run build
npm start
```

## 3. Database Initialization & Migrations
```bash
psql "$DATABASE_URL" -f ../schemas/postgres_schema.sql
psql "$DATABASE_URL" -f ../migrations/001_initial_schema.sql
psql "$DATABASE_URL" -f ../migrations/002_goals_automation_versions.sql
```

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
