# Lily AI Integration Contract — Assistant Plus Auto

## Existing project observations
The supplied v25 source already contains Kotlin components including
`TaskBox.kt`, `TaskBoxScreen.kt`, `WebTools.kt`, `JarvisAccessibilityService.kt`,
`LilyNews.kt`, and the voice stack. This is not proof that all requested
Assistant Plus Auto capabilities are implemented or tested.

The source's `docs/FINAL_INTEGRATION_STATUS_BN.md` identifies eight audio-kit
files. They are protected and must not be edited or renamed:
`AudioIO.kt`, `GeminiLive.kt`, `VoiceService.kt`, `Assistant.kt`,
`BluetoothAudioRoute.kt`, `Gemini.kt`, `LilyMicYield.kt`, `LilyVoice2.kt`.

## Required Android modules (recommended)
- `agent/model`: Task, TaskStep, TaskStatus, Approval, Checkpoint, Artifact.
- `agent/data`: Room entities, DAOs, migrations, repository.
- `agent/planner`: goal parsing and dependency graph.
- `agent/executor`: step runner, bounded retry, timeout and recovery.
- `agent/approval`: explicit approval gate and audit log.
- `agent/browser`: WebView/Custom Tabs handoff and optional remote adapter.
- `download`: resumable downloads and integrity checks.
- `news`: RSS/API ingestion, deduplication and corroboration.
- `research`: image/OCR/product candidate comparison.
- `voice-adapter`: wrapper around the protected existing audio files.

Prefer small new files and adapters. Do not rewrite existing audio components.

## Backend boundary
Remote browser work requires a separate authenticated backend, isolated
per-user browser sessions, queue/worker, encrypted secret handling, rate limits,
audit logging, and explicit user handoff for login/CAPTCHA. It is not supplied
by the Android source ZIP.

## Security requirements
- No secrets in source or public ZIP.
- Room persistence for task state; encrypted storage for tokens.
- Approval before externally visible or irreversible actions.
- Accessibility opt-in and user-visible.
- Respect Android lock-screen and background execution policies.
- Never bypass CAPTCHA, DRM, paywalls, or website access controls.

## Validation gate
Before declaring a feature complete:
1. Build the Android project with the documented Gradle/Termux workflow.
2. Run unit/instrumentation tests for task persistence and state transitions.
3. Test pause/resume and network-loss recovery.
4. Test approvals for posting, messaging, payment, and form submission.
5. Test downloads and checksum verification.
6. Test news deduplication and source/time display.
7. Verify all eight protected audio files have unchanged SHA-256 hashes.
8. Test on the target Android device and record Android version/OEM limitations.

A skill registry entry does not itself make features operational. Keep this skill
disabled until its runtime adapters are connected and acceptance tests pass.
