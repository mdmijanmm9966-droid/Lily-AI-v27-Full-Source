# Assistant Plus Auto Mode — Integration Note (বাংলা)

এই source ZIP-এ `skills/assistant-plus-auto/` নামে নতুন Skill Package যোগ করা হয়েছে।
এটি ব্যবহারকারীর দেওয়া Assistant Plus Auto Mode requirements-কে task lifecycle,
approval, browser, background work, download, product research, news, voice,
security এবং acceptance test-সহ কার্যকরী নির্দেশনায় সাজায়।

গুরুত্বপূর্ণ: Skill package একা Android feature তৈরি করে না। Task engine,
Room persistence, WorkManager, browser adapter, download manager, news/product
provider এবং cloud backend বাস্তবে যুক্ত ও পরীক্ষা করতে হবে।

ব্যবহারকারীর আটটি অডিও ফাইল অপরিবর্তনীয়:
AudioIO.kt, GeminiLive.kt, VoiceService.kt, Assistant.kt,
BluetoothAudioRoute.kt, Gemini.kt, LilyMicYield.kt, LilyVoice2.kt।
নতুন integration কেবল wrapper/adapter ফাইল দিয়ে করতে হবে। এই ZIP তৈরির সময়
উক্ত আটটি ফাইলের contents পরিবর্তন করা হয়নি; build/device test এই পরিবেশে করা হয়নি।
