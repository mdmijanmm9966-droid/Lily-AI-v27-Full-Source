Lily AI – Friend Circle and Voice Development Source

এই source-এ রাখা হয়েছে:
- Lily AI-এর বিদ্যমান Home, Chat, Settings, Notes, Code files, Task Box, phone tools ও Gemini Live voice modules.
- PIN-protected Admin & Page Studio: প্রথমবার নিজস্ব PIN তৈরি, custom HTML/CSS/JavaScript editor, preview, previous-version backup এবং restore.
- Friend Circle client: WebSocket signaling connection, private voice-call invitation, group-room join এবং WebRTC audio peer implementation.
- Voice/audio foundation: AudioIO, GeminiLive, Assistant, VoiceService, BluetoothAudioRoute এবং mic-yield modules.
- GitHub Actions workflow: push/dispatch-এ debug APK build; release signing secrets configure করলে signed release build.

গুরুত্বপূর্ণ সীমা ও সেটআপ:
1. Friend Circle চালাতে আলাদা signaling server, user authentication, presence directory এবং group-room relay দরকার। এই ZIP-এ server credentials বা hosted backend নেই।
2. WebRTC peer class direct audio peer connection-এর ভিত্তি দেয়; production group mesh, incoming-call routing, push notifications, TURN server এবং network-recovery পরীক্ষা বাকি। STUN-only setup সব নেটওয়ার্কে কাজ করবে না।
3. Page Studio শুধু custom HTML page edit/preview/restore করে; Android-এর compiled native Kotlin screen নিজে থেকে বদলায় না।
4. Automatic APK build GitHub Actions workflow দিয়ে হয় যখন repository-তে source push/dispatch করা হয়। Signed release-এর জন্য GitHub Secrets-এ LILY_KEYSTORE_BASE64, LILY_STORE_PASSWORD, LILY_KEY_ALIAS, LILY_KEY_PASSWORD যোগ করতে হবে। Keystore source ZIP-এ রাখা হয় না।
5. Android APK build এই পরিবেশে এখনো সম্পন্ন ও device-tested নয়। মূল source archive-এ Gradle wrapper executable/JAR ছিল না; workflow-তে hosted Gradle 8.9 ব্যবহার করা হয়েছে।
6. আগে PIN সেট করা না থাকলে Admin & Page Studio প্রথমবার নতুন PIN চাইবে। PIN হারালে app data clear করলে local page drafts-ও মুছে যেতে পারে।

Build (Termux): ./termux_build.sh
Build (GitHub): repository-তে push করুন অথবা Actions থেকে Build Lily APK চালান।


Natural Bangladeshi Bengali voice integration notes: docs/NATURAL_BANGLADESHI_VOICE_BN.md


নতুন Advanced Agent/API/Local Model নোট: docs/ADVANCED_AGENT_AND_MODELS_BN.md দেখুন। SMS tool কেবল SMS composer খুলে; Send ব্যবহারকারী নিজে করবেন। LocalModelManager GGUF ডাউনলোড/স্টোরেজ করে, llama.cpp inference runtime এই ZIP-এ নেই।


Latest integration details: see docs/FINAL_INTEGRATION_STATUS_BN.md. This update adds contact lookup, confirmation-gated SMS sending, ElevenLabs MP3 generation/share, and typed-chat API slot fallback. GGUF storage is present, but llama.cpp Android JNI inference is NOT bundled; see the status document before treating offline AI as available. APK/device build has not been verified in this environment.
