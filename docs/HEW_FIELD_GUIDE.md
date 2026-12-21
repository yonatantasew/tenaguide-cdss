# TenaGuide — Health Extension Worker (HEW) & TOT Field Guide

> **Prototype Disclaimer:** The 9 guideline sections and `AM / OM / TI / SO` translations bundled in this demo are simplified WHO-based reference summaries. Replace with **FMoH-approved HEP/ICCM manuals** and clinician-reviewed translations before any real patient use.

## 1. Getting Started
- Open **TenaGuide** on the Android tablet or phone.
- **Select language:** Tap the language pill in the top-right corner (`EN ▾`) to switch between:
  - **English (`EN`)**
  - **አማርኛ (`አማ`)**
  - **Afaan Oromoo (`OM`)**
  - **ትግርኛ (`TI`)**
  - **Soomaali (`SO`)**
  Your choice is saved automatically across app restarts.

## 2. Asking a Question (Text or Voice)
- **Quick prompts:** On a new chat screen, tap any clinical chip (maternal danger sign, IMCI fast breathing, stroke FAST).
- **Type a question:** Type in the bottom bar; the **Mic** icon turns into a blue **Send (`↑`)** arrow automatically.
- **Voice question:** Tap the **Mic** icon to start recording; the button turns red (**Stop**) with a *"● Listening… tap stop when finished"* pill. Tap **Stop** when done.
  - When **online**, voice recordings sync to the server for transcription and audio response.
  - When **offline**, audio is saved safely in the queue (`Offline queue · N pending`) and syncs automatically once connected.

## 3. Reading Triage Badges
| Badge | Meaning | Action |
|---|---|---|
| **Red — `URGENT REFERRAL`** | Potential emergency danger sign detected | Stabilize per protocol and refer immediately to nearest health center/hospital |
| **Green — `ROUTINE`** | No emergency danger sign matched | Follow standard protocol and counsel on return/danger signs |
| **Yellow — `SYNCING`** | Audio waiting for internet connection | Keep working; it syncs automatically when connected |
| **`OFFLINE · ...`** | Immediate local guideline response | Safe to read immediately; upgrades automatically when online |

Always check the **`Sources:`** box below each response (e.g., `ANC-2`, `IMCI-2`, `NCD-3`).

## 4. Playing & Stopping Audio (TTS)
- Tap **`Play Audio`** on any response to hear it read aloud.
- Tap **`Stop`** anytime to stop playback.
- Audio stops **automatically** when you lock the screen, switch apps, move TenaGuide to the background, open the menu, or start a new chat.

## 5. Managing Conversations
- Tap **`≡`** (top-left) to open your slide-out conversation drawer.
- Tap **`+  New chat`** (or **`+`** top-right) when seeing a new patient so threads stay separate.
- Tap any thread under **`Recent`** to revisit an earlier case.
- Tap **`Sync pending queue`** at the bottom of the drawer to force a manual sync when signal returns.

## 6. Field Troubleshooting (TOT Reference)
- **No signal / slow network:** Text queries still answer immediately offline in all 5 languages. Leave pending items queued; do not clear app data.
- **Voice recording says "No audio captured":** Check Microphone permission in Android Settings → Apps → TenaGuide → Permissions.
- **Offline audio sounds robotic:** Built-in phone TTS varies by language; online responses use higher-quality neural voices (`edge-tts`) once synced.
- **Escalation rule:** TenaGuide is a **decision-support aid only** — if clinical judgment conflicts with the app, follow FMoH protocol and refer/consult a supervisor.
