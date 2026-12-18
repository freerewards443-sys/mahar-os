# ZEE AI — Android Personal Assistant (v1.0)

Premium, voice-controlled, **Android-only** AI assistant for Rehan Ahmed Mahar.
Dark black/deep-navy theme, cyan/electric-blue glow, animated holographic orb
with listening/thinking/speaking states + waveform (per theme reference).

Package: `ai.zee.assistant` · versionCode 1 · versionName 1.0 · minSdk 24 · targetSdk 34
Stack: Kotlin, Jetpack Compose + Material 3 (compose-bom 2024.06.00), Coroutines.
Persistence: SharedPreferences + JSON (chosen over Room/DataStore for v1.0 build
reliability); API keys in Android Keystore AES-256-GCM encrypted storage.

## What works in v1.0 (real, tested in CI)

- **Dashboard**: animated orb (rotating rings, particles, pulse), waveform,
  mic button, text input, persisted conversation, quick commands, battery/
  storage/network cards, installed-apps launcher, bottom nav
  (Home/Gaming/Studio/Social/Tasks/Files/Settings), splash, dark/light theme.
- **Voice**: Android SpeechRecognizer (en-US / ur-PK selectable), Android TTS
  (female default where device offers one, male option), speed/pitch sliders,
  barge-in Stop. Roman Urdu + English mixed commands.
- **"Hey ZEE" listening mode**: toggle in Settings; wake phrase detected while
  ZEE screen is open, foreground notification shows mode is ON.
  *Honest limit:* Android does not allow unrestricted background mic listening
  (battery/privacy) — screen off = push-to-talk mic button.
- **Offline command router** (unit-tested): open apps (YouTube, CapCut, PUBG,
  WhatsApp, Facebook, Instagram, TikTok, Pinterest, Threads, VN, KineMaster,
  Settings, Camera, Gallery, Downloads...), volume, torch, battery, storage,
  time/date, reminders, gaming mode, DND settings, web search, navigation,
  help/identity. Not-installed apps are reported honestly.
- **Online AI brain — your own API key (Mahar AI pattern)**: first-start setup
  (skippable), Settings to add/change/remove anytime, providers
  **Gemini / Groq / OpenRouter** with free default models
  (gemini-3.5-flash-lite / openai/gpt-oss-120b / openrouter/free), editable
  model, **fallback chain** (primary fails → next saved key), masked after
  saving, **Test Connection** with honest result, Keystore-encrypted, never
  hardcoded/logged. Offline router always handles device commands instantly.
- **Gaming Assistant**: battery/storage/network, session timer, PUBG launch
  (package detection), DND shortcut, sensitivity/gyro/training guidance,
  screenshot picker + saved match notes. *No cheats* — boundary stated in-app.
- **Video Studio**: pick video (duration/resolution/size probed), templates
  (Educational/Vocab/Grammar/MCQ/Kids/Documentary/Story/Shorts/Reels/TikTok),
  editing plan + script outline + captions (editable, copy), aspect presets
  9:16/16:9/1:1/4:5, share to CapCut/VN/KineMaster with approval.
  *Limit:* CapCut has no public automation API; built-in rendering
  (trim/merge) is next phase — ZEE never fakes render success.
- **Social Manager**: per-platform title/description/hashtags/caption
  (YouTube/Facebook/Instagram/TikTok/Pinterest/Threads), copy, publishing
  checklist, approval checkbox before share, share intent to platform app,
  local publishing log. *Limit:* direct OAuth API upload needs each
  platform's developer approval/credentials — next phase; manual workflow now.
  No passwords stored, ever.
- **Files**: recent videos/images/audio/docs via MediaStore (permission-gated),
  search, open/share (approval), send video to Studio. No delete in v1.0
  (originals preserved).
- **Tasks/Reminders**: create/list/complete/delete (approval), AlarmManager
  notification reminders.
- **Memory/Settings**: "yaad rakho ..." memory, view/add/clear, clear history,
  voice/wake/theme controls, permissions status, privacy/about (local vs online).
- **Semi-automatic safety**: approval dialog before share/publish/delete/
  key-removal actions.

## Build / release

GitHub Actions workflow `.github/workflows/build-zee-apk.yml`:
unit tests → emulator smoke (API 29 + 34, launch + restart) → signed release
(permanent Mahar key from GitHub secrets + cert SHA-256 guard) →
release tag `zee-android-1`, asset `ZEE.apk`. Installs alongside Mahar AI
(different package). Not phone-verified until tested on device.

## User manual (quick)

1. Pehli dafa app khule to API key lagayein (Gemini/Groq/OpenRouter — free key
   ke links setup screen par hain) ya Skip kar dein.
2. Mic dabayein aur bolain: "YouTube kholo", "awaz barhao", "battery kitni hai",
   "gaming mode on karo", "yaad dilao video upload karna hai".
3. "Help" bolain to saari commands milengi.
4. Video ke liye Studio tab, publish ke liye Social tab, PUBG ke liye Gaming tab.
5. Key badalni ho to Settings → Online AI Brain.

## Roadmap (next phases)

- OAuth direct upload per platform (after developer approvals).
- Built-in video rendering (MediaCodec trim/merge/captions burn-in).
- Stronger wake-word (dedicated engine) within Android limits.
- Neural TTS provider option; screenshot stats analysis with vision model.
