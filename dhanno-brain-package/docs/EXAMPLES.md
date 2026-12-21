# Example Requests & Responses (Contract v1)

## 1. POST `/dhanno/v1/chat`
Request:
```json
{
  "message": "बिना स्टॉप लॉस के all in कर दूँ क्या?",
  "sessionId": "session-01",
  "language": "hi-IN",
  "modelTier": "GENERAL",
  "includeMemory": true
}
```
Response (when backend `GEMINI_API_KEY` is unconfigured):
```json
{
  "reply": "[GEMINI_API_KEY सेट नहीं है — Backend Placeholder] नमस्ते अजय जी! भाव=CONCERN। लाइव Gemini उत्तर के लिए बैकएंड .env में GEMINI_API_KEY सेट करें।",
  "language": "hi-IN",
  "emotion": "CONCERN",
  "modelUsed": "unconfigured-placeholder",
  "isPlaceholder": true,
  "verificationNotes": [
    "Secret redaction applied.",
    "Risky phrase flagged for polite disagreement.",
    "Real-money trading safety lock active."
  ],
  "latencyMs": 1
}
```

## 2. POST `/dhanno/v1/memory/sync`
Request:
```json
{
  "deviceId": "pixel-ajay",
  "lastSyncMs": 0,
  "items": [
    {
      "id": "mem-1",
      "type": "PREFERENCE",
      "key": "primary_language",
      "content": "Hindi (hi-IN)",
      "version": 1,
      "updatedAtMs": 1766290000000
    }
  ]
}
```
Response:
```json
{
  "acceptedCount": 1,
  "conflicts": [],
  "serverItems": [
    {
      "id": "mem-1",
      "type": "PREFERENCE",
      "key": "primary_language",
      "content": "Hindi (hi-IN)",
      "version": 1,
      "updatedAtMs": 1766290000000
    }
  ],
  "serverTimeMs": 1766290000100
}
```

## 3. POST `/dhanno/v1/tools/invoke` (Safety Lock Demo)
Request:
```json
{ "toolId": "trading.live_order", "params": { "symbol": "NIFTY", "side": "BUY" } }
```
Response (`HTTP 403`):
```json
{
  "toolId": "trading.live_order",
  "success": false,
  "output": "Real-money trading is hard-locked disabled by server policy.",
  "requiresApproval": true
}
```
