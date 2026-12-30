# Lily AI — Natural Bangladeshi Bengali Voice

## Included from the user's `Lily Audio All ZIP.zip`

The following eight Kotlin files are included in `app/src/main/kotlin/com/lily/assistant/`:

- `AudioIO.kt`
- `GeminiLive.kt`
- `VoiceService.kt`
- `Assistant.kt`
- `BluetoothAudioRoute.kt`
- `Gemini.kt`
- `LilyMicYield.kt`
- `LilyVoice2.kt`

The first six audio/core files were already byte-for-byte identical in the target source. The user's `LilyMicYield.kt` replaces the target version, and `LilyVoice2.kt` is added.

## Voice behavior instructions added

The Gemini Live system prompt now explicitly requests:

- Natural Bangladeshi Bengali pronunciation and a feminine-sounding voice.
- Clear Bengali pronunciation and natural Bangla-English code-switching.
- Human-like intonation, gentle emotion, conversational pauses and breathing where supported by the model.
- Sweet, friendly, professional delivery without robotic cadence.
- Listening to the complete user turn, avoiding repeated questions, and asking one concise clarification only when necessary.
- Stopping speech when the user interrupts, then listening and responding after the user finishes.

The selected Friendly/Sweet/Professional/Expressive voice delivery preference is included in the system prompt.

## Interruption behavior

- Gemini Live automatic activity detection remains enabled with high start sensitivity, 300 ms prefix padding and 800 ms end-of-speech silence in the user's `GeminiLive.kt`.
- The existing `Assistant` callback flushes queued output when Gemini reports `interrupted`.
- Manual barge-in now unmutes the input and flushes queued playback; it no longer toggles the microphone into mute.
- `LilyVoice2.kt` is reachable from Settings → Voice & language → Advanced Voice Settings.

## Streaming, recovery and background behavior

- Audio input/output continues to use the existing PCM streaming path.
- Existing jitter buffering, echo cancellation/noise suppression/gain control and Bluetooth routing remain in the supplied audio files.
- Existing session resumption remains in `Assistant.kt` / `GeminiLive.kt`; reconnect now retries up to eight times with increasing backoff (up to 15 seconds) before reporting failure.
- `VoiceService.kt` continues to run as a microphone foreground service with a notification and partial wake lock.
- `LilyMicYield.kt` is the exact user-supplied file and is included for yielding the microphone to phone calls/other recording apps.

## Important technical limits — not a promise of 100% human voice

- The system prompt guides voice style; it cannot guarantee an exact accent, female timbre, breathing sounds, or emotion. Those depend on the selected Gemini Live model and prebuilt voice.
- Gemini Live currently controls actual generated voice speed and pitch. The advanced screen stores speed/pitch preferences but the current API integration does not apply those values to the generated audio; the UI says so explicitly.
- Automatic interruption depends on the Live model's VAD/server response and network latency. Manual barge-in flushes local playback immediately.
- Weak-network recovery is limited by the existing retry policy; it is not an unlimited offline mode.
- Android background microphone operation requires runtime permission and a visible foreground-service notification. Device battery management may still stop the service.
- Real-device testing is required for Bangla pronunciation, interruption latency, Bluetooth/AirPods, WhatsApp microphone sharing, screen-off behavior, battery use and long sessions.
