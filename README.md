# Nova AI (100% Free Custom Android Assistant)

Built for **Samsung Galaxy A34 5G (One UI)** — native Kotlin + Jetpack Compose.

## What's Included (Phase 1)
- **Full Phone Control (No Root):** `AccessibilityService` (read screen, tap text, type text, scroll, back, home, notifications).
- **Notification Reader:** `NotificationListenerService` captures recent notifications.
- **Device Actions:** Open apps, battery status, set alarms, adjust media volume.
- **Free AI Brain:** Uses **Google AI Studio Gemini API (free tier)** with function calling.
- **Custom Voice Wake-Up:** Foreground microphone service (`WakeWordService`) listening for your custom wake phrase.
- **Full Customization:** Assistant name, wake phrase, personality/system prompt, voice speed/pitch, auto-speak, and blocked safety apps (PhonePe, GPay, Paytm pre-blocked).
- **Free Cloud APK Build:** Includes `.github/workflows/build-apk.yml` so GitHub Actions compiles your `.apk` automatically (no Android Studio needed).

## How to Build & Install on Your Galaxy A34 5G (100% Free)
1. Get a free Gemini API key from https://aistudio.google.com/apikey
2. Create a free GitHub repository, upload all files from this folder (including `.github/workflows/build-apk.yml`).
3. Open the **Actions** tab on GitHub -> **Build Debug APK** -> download `NovaAI-debug-apk` (`app-debug.apk`).
4. Install `app-debug.apk` on your Galaxy A34 5G (allow "Install unknown apps" for your browser/files app).
5. Open **Nova AI -> Customize**:
   - Paste your free Gemini API key and tap **Save Settings**.
   - Tap **Enable Screen** -> enable Nova AI under Accessibility (Installed apps).
   - Tap **Enable Notifs** -> allow Nova AI notification access.
   - Tap **Start Wake Word** to test hands-free wake up.

## Important Samsung One UI Settings (So It Never Gets Killed)
- **Settings -> Apps -> Nova AI -> Battery -> Unrestricted**
- **Settings -> Device care -> Battery -> Background usage limits -> Never auto sleeping apps -> add Nova AI**
- Optional instant launch: **Settings -> Advanced features -> Side button -> Open app -> Nova AI**

## Next Upgrades We Can Add
- True offline low-battery wake word (**Vosk** / **openWakeWord** model).
- Multi-step autonomous screen loop (keep observing & tapping until a task finishes).
- Custom routines/macros ("Bedtime", "Drive mode", "Study mode").
- Floating overlay bubble.
