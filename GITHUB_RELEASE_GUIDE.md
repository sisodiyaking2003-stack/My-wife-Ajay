# Private GitHub Release & Signed APK Guide

## 1. Publish to a **Private** GitHub Repository

> Always create the repository as **Private**. Verify `.gitignore` blocks `.env`, `*.keystore`, `*.jks`, and `debug.keystore.base64`.

```bash
git init
git status   # Confirm NO .env, *.jks, *.keystore, or *service-account*.json are staged!
git add .
git commit -m "DHANNO AI Final Master Build v1.0 (com.ajaysisodiya.dhannoai)"
git branch -M main
git remote add origin https://github.com/<your-username>/dhanno-ai-private.git
git push -u origin main
```

Or use the **AI Studio GitHub panel** button directly from chat to connect and sync.

## 2. Release APK Signing (Outside This Container)

Because private upload keys are never stored in AI Studio or Git:

1. Generate your private upload keystore locally (keep a safe offline backup):
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Add the Release **SHA-1** and **SHA-256** fingerprints to Firebase Console under `com.ajaysisodiya.dhannoai`.
3. Build the signed Release APK/AAB:
   ```bash
   export KEYSTORE_PATH=/path/to/my-upload-key.jks
   export STORE_PASSWORD='your-store-password'
   export KEY_PASSWORD='your-key-password'
   ./gradlew :app:assembleRelease :app:bundleRelease
   ```
4. Verify signature:
   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```

## 3. Recommended Upgrade Workflow

- Before upgrading Room schemas, increment `@Database(version = ...)` and add an explicit `Migration(old, new)` object (never use destructive migration).
- Keep all unimplemented/future features registered in `FutureFeatureRegistry` using the 8 standard statuses (`IMPLEMENTED`, `PARTIALLY_IMPLEMENTED`, `PLANNED`, `PENDING`, `REQUIRES_API_KEY`, `REQUIRES_EXTERNAL_SERVICE`, `REQUIRES_NEW_APK_BUILD`, `UNAVAILABLE`).
- Run `./gradlew :app:testDebugUnitTest :app:assembleDebug` and `node --test firestore.test.js` before every release tag.
