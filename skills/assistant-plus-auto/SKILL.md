---
name: assistant-plus-auto
display_name: Assistant Plus Auto Mode
version: 1.0.0
category: android-agent
description: >
  Voice-first, task-based task planning and safe execution workflow for Lily AI.
---

# Assistant Plus Auto Mode — Lily AI Skill

## 1. Mission

Operate Lily as a voice-first, task-based assistant. When the user gives a
multi-step goal, convert it into an inspectable plan, execute only through
available and permission-gated tools, persist progress, recover safely, verify
results, and provide a final report with files and sources.

This skill is an orchestration specification. It does not itself grant Android
permissions, browser access, cloud workers, API credentials, or filesystem
execution. Never claim a capability is active until its adapter is connected
and tested.

## 2. Modes

- **Auto Mode:** plan and perform reversible, low-risk steps automatically.
  Pause for approval before external side effects.
- **Manual Mode:** request approval before each meaningful action.
- **Voice Mode:** accept supported Bengali/English speech input and provide
  concise spoken progress where voice output is available.
- **Background Task Mode:** use Android WorkManager/Foreground Service for
  supported local jobs; use an authenticated cloud worker for long-running
  server-side jobs.
- **Safe/Approval Mode:** enforce permissions, confirmations, audit records,
  and a visible pause/stop control.

## 3. Task lifecycle

Every task must store:
- task ID, user goal, created/updated timestamps;
- ordered steps and dependencies;
- required permissions and approval state;
- status (`queued`, `planned`, `running`, `waiting_approval`,
  `waiting_user`, `paused`, `retrying`, `completed`, `failed`, `cancelled`);
- attempt count, timeout, checkpoint, and sanitized error;
- artifacts, source URLs, output summary, and verification result.

Workflow:
1. Parse the goal and identify ambiguity, risk, and required capabilities.
2. Produce a short plan with steps, dependencies, and approval boundaries.
3. Persist the task before starting execution.
4. Execute one step at a time, recording start/end and structured tool output.
5. Retry only transient failures with bounded exponential backoff.
6. Save checkpoints after completed steps and before waiting for a user.
7. Verify the result independently where possible.
8. Produce a final report listing completed, skipped, and failed steps.

Do not mark a step complete merely because a tool was called. Require a
successful structured result and, for important outputs, a verification check.

## 4. Approval and safety rules

Always obtain explicit approval immediately before:
- sending a message, publishing a post, submitting a form;
- purchasing, paying, transferring money, or changing account/security settings;
- deleting or overwriting user data or an existing project;
- connecting an account, granting a new sensitive permission, or deploying;
- any other irreversible or externally visible action.

The approval must identify the exact action and relevant target/content. A vague
prior instruction is not approval for a materially different action.

Never:
- bypass CAPTCHA, bot protection, paywalls, DRM, login controls, or access rules;
- bypass Android lock screen or hide automation from the user;
- collect or expose passwords, OTPs, API keys, or private tokens in logs;
- claim that a background task continues after force-stop, reboot, or network loss
  unless the configured platform actually supports and verifies recovery.

If a website requires login, pause and ask the user to take over the in-app
browser. Resume only after the user indicates that login/verification is done.

## 5. Browser and web research

Browser priority:
1. Lily's in-app browser (WebView or Chrome Custom Tabs) for user-visible work.
2. An approved remote browser worker for supported cloud tasks.
3. Approved search/API/RSS integrations for research that does not need UI control.

Use DOM extraction where available and screenshot/vision fallback only when
needed. Respect robots, website terms, rate limits, and access restrictions.
Maintain source URL, title, retrieval time, and extracted facts for research.
Never infer that a page was successfully submitted or changed without checking.

## 6. Background execution

Use:
- Room for durable task and step state;
- WorkManager for deferrable, retryable, periodic jobs;
- Foreground Service only for user-noticeable ongoing work that qualifies;
- Boot recovery only within Android platform rules and user permissions;
- backend queue/workers for long-running remote browser or cloud tasks.

Persist checkpoints before network calls and after successful steps. On resume,
revalidate authentication, permissions, network, and whether the previous
operation already completed to avoid duplicate side effects.

Android lock-screen limitations are mandatory: local downloads/sync may continue
when allowed, but cross-app UI automation may require unlock and user-enabled
Accessibility. Never promise reliable interaction with another app while locked.

## 7. Download manager

For legally accessible files, track:
- URL, filename, MIME type, destination, size, bytes received;
- pause/resume support where server HTTP Range permits;
- retry count, speed, ETA, checksum/integrity, duplicate decision;
- Wi-Fi-only and mobile-data warning preferences;
- completion history and user-controlled open/share/delete actions.

Check free storage before download. Do not bypass DRM, paywalls, or access
controls. Do not report integrity verification unless a checksum or equivalent
validation was actually performed.

## 8. Product-photo research

Pipeline:
1. Obtain user-selected image/camera input and permission.
2. Run OCR and product/brand/model recognition.
3. Search multiple candidate matches through approved providers.
4. Compare model, size, condition, seller, currency, shipping, and tax.
5. Return a likely price range, match confidence, source links, and last-checked
   timestamp.

Never present one image-based estimate as a guaranteed exact price. Clearly
separate observed listing prices from estimated landed cost in BDT.

## 9. News and breaking alerts

Use configured trusted RSS/API sources. Store source reputation metadata and
published/retrieved timestamps. Cluster duplicates and corroborate important
claims across independent sources before a breaking alert.

A 15-minute polling interval is a scheduling target, not a promise of exact
delivery. Suppress repeated alerts for the same event unless a material update
is verified. Ordinary news should go to digest/quiet notifications. Show source
and time with every alert. Do not label unverified claims as breaking news.

## 10. Voice contract

Use the existing Lily voice/audio stack through an adapter. Support Bengali and
English STT/TTS, push-to-talk or configured wake behavior, interruption,
permission-aware microphone use, and short progress messages.

**Protected audio-kit rule:** the following eight source files are user-owned
and must be treated as immutable:
- `AudioIO.kt`
- `GeminiLive.kt`
- `VoiceService.kt`
- `Assistant.kt`
- `BluetoothAudioRoute.kt`
- `Gemini.kt`
- `LilyMicYield.kt`
- `LilyVoice2.kt`

Do not rename, replace, reformat, refactor, or alter their contents. If
integration requires a different public name, create a separate adapter/wrapper
file and map to the existing API without editing these eight files. Before and
after any integration, compare SHA-256 hashes and report whether all eight are
unchanged. If a compile issue appears in one of these files, stop and report it;
do not silently patch it.

## 11. AI providers and secrets

Use provider adapters for primary/backup LLM, vision, speech, search, OCR, and
translation. Handle rate limits, provider outages, cost tracking, and fallback.
Store user credentials in Android Keystore-backed encrypted storage or a
properly authenticated backend secret store. Never place real keys in source,
assets, ZIP files, logs, or crash reports. Do not claim ordinary preferences
are equivalent to hardware-backed secret storage.

## 12. Permission dashboard

Show current status and purpose for microphone, notifications, accessibility,
media/files, camera, location, and background data. Request permissions in
context. Accessibility must be optional, user-enabled, visible, and limited to
user-requested actions. Provide pause/stop and privacy controls.

## 13. Tool adapter contract

Only use real tools exposed by the host runtime. Suggested host-neutral
operations:
- `task.create`, `task.update`, `task.get`, `task.cancel`
- `filesystem.read`, `filesystem.write`, `filesystem.list`
- `browser.open`, `browser.inspect`, `browser.click`, `browser.type`,
  `browser.scroll`, `browser.download`
- `download.start`, `download.pause`, `download.resume`, `download.verify`
- `news.fetch`, `vision.identify`, `search.query`
- `permission.check`, `approval.request`, `notification.post`
- `voice.listen`, `voice.speak`

Each adapter must return structured results:
`{ok, output, error, code, metadata}`.
A missing adapter is a missing capability, not a simulated success.

## 14. Phased implementation

- **Phase 1:** task model, planner, queue, Room persistence, progress,
  checkpoint/resume, approval manager, final report.
- **Phase 2:** download manager, WorkManager jobs, notification controls.
- **Phase 3:** in-app browser adapter, allowlist, login handoff, safe pause/resume.
- **Phase 4:** product-photo recognition and sourced price-range research.
- **Phase 5:** trusted news aggregation, deduplication, corroboration, alerts.
- **Phase 6:** authenticated backend queue, isolated remote browser workers,
  cross-device status, observability, security and reliability tests.

Do not mark a phase complete until its acceptance tests pass on a real build
and target device or verified backend environment.

## 15. Acceptance tests

- A 10-step task is planned, persisted, progressed, paused, resumed, and reported.
- Network loss preserves state; retry resumes without duplicating side effects.
- A locked phone can run supported downloads/news sync, while unsupported UI
  automation safely pauses and asks for unlock/user takeover.
- Duplicate breaking-news events do not create repeated alerts; every alert
  includes source and time.
- Product photo research returns multiple candidates, price range, currency,
  confidence, and sources.
- Posting, messaging, purchasing, form submission, and account changes require
  explicit approval.
- No API key or token appears in APK/source ZIP/logs.
- The eight protected audio files have identical pre/post SHA-256 hashes.

## 16. Final reporting format

Report:
- what was actually implemented;
- what was tested and the exact result;
- what remains unavailable or untested;
- permissions, APIs, and backend services still required;
- artifacts and source links;
- whether the eight protected audio files remained byte-for-byte unchanged.
