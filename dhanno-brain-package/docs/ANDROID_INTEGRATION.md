# Integrating DHANNO AI Brain into Your Existing Android App

Package namespace is preserved (`com.example.dhanno.*`). You can embed either the **in-process Master Brain** or the **remote HTTP/SSE adapter** without rebuilding your UI.

## Option A — Direct In-Process Embedding
```kotlin
val db = DhannoDatabase.getInstance(context)
val brain = DhannoMasterBrain(database = db, appContext = context)

// Process Hindi / Hinglish / English turn
val result = brain.processMessage("आज का व्यापार प्लान बनाओ")

// Run multi-agent plan
val plan = brain.orchestrator.createAndRun("Weekly business & trading review")

// Invoke permission-checked tool
val toolRes = brain.toolRegistry.invoke(
    toolId = "trading.position_size",
    params = mapOf("capital" to "100000", "riskPct" to "1", "entry" to "250", "stopLoss" to "240", "target" to "275"),
    actor = "Ajay Sisodiya",
)
```

## Option B — Remote Backend API Adapter (`DhannoClient`)
```kotlin
val client = DhannoClient(
    baseUrl = "https://your-dhanno-backend.example.com/dhanno/v1/",
    tokenProvider = { authTokenFromSecureStorage },
)

val reply = client.safeChat(
    ChatRequestDto(message = "नमस्ते धन्नो, मेरा आज का लक्ष्य याद दिलाओ", language = "hi-IN")
)

// Streaming SSE
client.streamChat(sessionId = "s1", message = "मेरा व्यापार विश्लेषण करो")
    .collect { sseChunk -> /* append to UI */ }
```

## Enabling Live Gemini & Firestore Later
1. In AI Studio, accept the Firebase setup prompt to provision Firebase Auth (Google Sign-In), Firestore, App Check, and Firebase AI Logic.
2. Uncomment the Firebase dependencies in `app/build.gradle.kts`.
3. Implement `FirebaseAiLogicRepository : AiRepository` and pass it into `DhannoMasterBrain(..., aiRepository = ...)`.
4. Implement `FirestoreCloudSyncAdapter : CloudSyncAdapter` using `dhanno-brain-package/schemas/firestore.rules.reference`.
