# Lily AI — Advanced Agent, API Routing ও Local Model (বাংলা)

## এই আপডেটে রাখা হয়েছে
- আলাদা `Lily Audio All ZIP.zip` থেকে দেওয়া আটটি ফাইল হুবহু কপি করা হয়েছে: `AudioIO.kt`, `GeminiLive.kt`, `VoiceService.kt`, `Assistant.kt`, `BluetoothAudioRoute.kt`, `Gemini.kt`, `LilyMicYield.kt`, `LilyVoice2.kt`।
- বিদ্যমান Accessibility ভিত্তিক screen read/tap/click/type/scroll/open-app কাজের কাঠামো রাখা হয়েছে। Android Settings → Accessibility থেকে Lily service চালু না করলে অন্য অ্যাপ নিয়ন্ত্রণ সম্ভব নয়। সব অ্যাপের সব স্ক্রিনে কাজের নিশ্চয়তা নেই; secure/password/DRM/CAPTCHA/ব্যাংকিং স্ক্রিনে Android বা অ্যাপ বাধা দিতে পারে।
- SMS-এর জন্য `sms_draft` tool যোগ হয়েছে। এটি recipient ও message দিয়ে ডিফল্ট SMS composer খোলে; ব্যবহারকারী নিজে দেখে Send চাপবেন। Call ও WhatsApp action-এ আগের confirmation নিয়ম বহাল।
- OpenRouter free model catalog runtime-এ দেখে task অনুযায়ী free model বাছাইয়ের চেষ্টা করে। Free model-এর availability, rate limit ও provider policy বদলাতে পারে।
- Grok (xAI) provider ও `grok-3-mini` default যোগ করা হয়েছে।
- Settings → Connections-এ ElevenLabs API key field যোগ হয়েছে। `ElevenLabsTts.generate()` text থেকে MP3 bytes ফেরত দেয়; voice ID আলাদাভাবে দরকার।
- `LocalModelManager` GGUF ফাইল নিরাপদভাবে app-specific storage-এ ডাউনলোড/লিস্ট করে।

## গুরুত্বপূর্ণ: TigerLLM / offline inference

REDMI 15C-এর 6 GB physical RAM ও 2 GB extended RAM-এর জন্য বড় 9B/12B মডেল সুপারিশ করা হয়নি। প্রথম পরীক্ষা ছোট 1B Q4 GGUF দিয়ে করা উচিত। Extended RAM আসল RAM-এর সমান নয়।

`LocalModelManager` এখন model download/storage helper মাত্র। এই ZIP-এ llama.cpp-এর compiled Android JNI runtime, native `.so` libraries, model tokenizer/runtime binding বা end-to-end inference adapter অন্তর্ভুক্ত নেই। তাই GGUF ডাউনলোড করা গেলেও শুধু এই helper দিয়ে TigerLLM উত্তর তৈরি করবে না। Inference চালু করতে llama.cpp Android NDK build, ABI-specific native libraries এবং Kotlin JNI bridge আলাদা করে build/test করতে হবে। TigerLLM-এর 3B official variant এই প্রকল্পে যাচাইকৃত নয়।

## API routing সীমা

- Gemini Live voice এখনও Gemini Live API-তেই চলে; OpenRouter/Grok-এর সাধারণ chat completion endpoint Gemini Live-এর বিকল্প নয়।
- OpenRouter free model auto-selection catalog-এ পাওয়া `:free` বা zero-priced model থেকে বেছে নেয়; কিন্তু provider rate limit/availability অনুযায়ী ব্যর্থ হতে পারে।
- Grok/OpenRouter/Gemini text chat routing বিদ্যমান `ApiProviders.chatDual()`-এর মাধ্যমে হয়। Tool/function calling compatibility provider ও model অনুযায়ী ভিন্ন; সব model-এ একই রকম phone-control tool support নিশ্চিত নয়।
- ElevenLabs TTS client যোগ হয়েছে, কিন্তু বর্তমান Gemini Live playback path স্বয়ংক্রিয়ভাবে ElevenLabs-এ বদলানো হয়নি। সেটি ব্যবহার করতে text-response playback pipeline-এ MP3 playback ও voice-mode selection যুক্ত করতে হবে।
- API keys বর্তমান app preference storage-এ রাখা হয়; production distribution-এর আগে Android Keystore-backed encrypted storage-এ স্থানান্তর করা উচিত। কোনো key এই source ZIP-এ রাখা হয়নি।

## Android permissions ও ব্যবহার

- Settings → Connections-এ provider/key/model সেট করে Save করো।
- OpenRouter key দিলে free model catalog auto-discovery হবে; free model ID manually বসানো বাধ্যতামূলক নয়।
- ElevenLabs key বসাও; ElevenLabs account থেকে Voice ID নিতে হবে।
- Settings → Accessibility থেকে Lily service চালু করো; তারপর app switching, screen read, tap, click, type ও scroll ব্যবহার করো।
- Call/SMS/Contacts-এর runtime permission Android prompt থেকে অনুমোদন করতে হবে। SMS composer খুলবে; Send চাপা ব্যবহারকারীর কাজ।

## Build ও verification

এই source archive-এ Gradle Wrapper JAR ছিল না। তাই এই পরিবর্তিত ZIP-কে এখানে APK-build-tested বা device-tested বলা হচ্ছে না। Termux-এ Gradle 8.9 ও Android SDK/NDK উপযুক্তভাবে সেট করে compile করতে হবে। Compile error হলে সম্পূর্ণ Gradle output সংগ্রহ করে ঠিক করতে হবে।
