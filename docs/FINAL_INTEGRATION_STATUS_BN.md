# Lily AI — Final Integration Status (বাংলা)

## এই আপডেটে বাস্তবে যুক্ত করা হয়েছে

1. **Cross-app Accessibility Agent**: `JarvisAccessibilityService` ও `PhoneTools` দিয়ে স্ক্রিন পড়া, ট্যাপ, লং-প্রেস, স্ক্রল, টাইপ, Back/Home/Recents, অ্যাপ খোলা ও URL খোলা। Android Settings থেকে Accessibility service ব্যবহারকারীকে নিজে চালু করতে হবে। সব অ্যাপ/স্ক্রিনে Android-এর নিরাপত্তা-সীমা অতিক্রম করা যাবে না।
2. **Contacts**: `find_contact` দিয়ে অনুমতি থাকলে নাম থেকে নম্বর খোঁজা; `call_contact`-এ কলের আগে আলাদা user confirmation বাধ্যতামূলক।
3. **SMS**: `sms_draft` রিভিউ করার জন্য SMS app খোলে। `sms_send` শুধু exact recipient ও message পড়ে user-এর স্পষ্ট `yes` পাওয়ার পর `confirmed=true` হলে Android SmsManager ব্যবহার করে; SEND_SMS permission প্রয়োজন। Carrier delivery নিশ্চিত নয়।
4. **Audio generation**: ElevenLabs API key এবং Voice ID Settings-এ সংরক্ষণ করা যায়। `generate_audio` MP3 তৈরি করে Android share sheet খোলে; কোন অ্যাপে পাঠানো হবে এবং Send চাপা হবে কি না ব্যবহারকারী নিজে ঠিক করবেন। API usage/plan অনুযায়ী চার্জ হতে পারে।
5. **API routing**: Typed chat-এ Gemini/OpenAI-compatible/OpenRouter/Grok ইত্যাদি দুই slot-এর key ব্যবহার করা যায়। প্রথম slot ব্যর্থ হলে দ্বিতীয় slot fallback। Gemini-র উপলভ্য model list থেকে task-appropriate model বাছাই এবং OpenRouter-এর account-visible free model list থেকে model নির্বাচন করার logic রয়েছে। Free model-এর availability/limits বদলাতে পারে; সবসময় বিনামূল্যে বা সচল থাকার নিশ্চয়তা নেই।
6. **Audio kit**: `Lily Audio All ZIP.zip`-এর আটটি Kotlin ফাইল মূল source tree-তে অন্তর্ভুক্ত: `AudioIO.kt`, `GeminiLive.kt`, `VoiceService.kt`, `Assistant.kt`, `BluetoothAudioRoute.kt`, `Gemini.kt`, `LilyMicYield.kt`, `LilyVoice2.kt`।

## এখনো অসম্পূর্ণ / সীমাবদ্ধ

- **TigerLLM/GGUF inference**: `LocalModelManager` শুধু GGUF ডাউনলোড/স্টোর করে। Android NDK-তে build করা llama.cpp JNI runtime এই source-এ নেই। তাই GGUF নামালেই offline AI চালু হবে না। REDMI 15C (6 GB physical RAM)-এ 1B Q4-ই প্রথমে পরীক্ষা করা উচিত; 3B-ও নিশ্চিত নয়।
- **ElevenLabs live replacement**: ElevenLabs এখন explicit `generate_audio` tool দিয়ে MP3 বানায় ও share sheet খোলে। এটি Gemini Live-এর realtime voice engine-কে প্রতিস্থাপন করে না।
- **All-app control**: Accessibility API দিয়ে অনেক সাধারণ UI action করা যায়; banking/payment/DRM/secure screens, কিছু WebView/custom canvas, permission dialogs এবং Android/OEM restrictions-এ কাজ নাও করতে পারে।
- **Build/device validation**: এই পরিবেশে Android SDK/Gradle executable ও REDMI 15C device নেই; তাই APK build, runtime test বা device compatibility যাচাই করা হয়নি। Termux-এ build এবং ফোনে পরীক্ষা আবশ্যক।

## API key নিরাপত্তা

কোনো API key source code বা ZIP-এ রাখা হয়নি। Keys app preferences-এ থাকে; এটি production-grade encrypted secret vault-এর সমতুল্য নয়। ফোন হারালে/রুটেড হলে ঝুঁকি থাকতে পারে। API key কাউকে পাঠাবে না এবং GitHub-এ commit করবে না।

## ব্যবহারকারীর সেটআপ

- Settings → Connections: API 1/2 provider ও key দাও; OpenRouter/Grok-এর জন্য সংশ্লিষ্ট provider বেছে নাও।
- Settings → Connections → ElevenLabs: API key এবং Voice ID দাও, Save করো।
- Android Settings → Accessibility → Lily service ON করো।
- Android App permissions-এ Contacts, Phone, SMS ইত্যাদি প্রয়োজন অনুযায়ী অনুমতি দাও।
- Voice assistant-এর realtime Gemini Live কথোপকথনের জন্য এখনও অন্তত একটি Gemini API key প্রয়োজন। Typed chat অন্য configured provider দিয়েও চলতে পারে।
