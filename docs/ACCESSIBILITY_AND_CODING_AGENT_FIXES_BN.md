# Lily AI — Accessibility ও Coding Agent সংশোধন

## এই প্যাকেজে যা করা হয়েছে
- Accessibility চালু আছে কি না, সেটি Android-এর `ENABLED_ACCESSIBILITY_SERVICES` তালিকা থেকে পরীক্ষা করা হয়; শুধু service instance দেখে ভুলভাবে বন্ধ দেখায় না।
- Accessibility service reconnect হলে service configuration আবার প্রয়োগ করে।
- Window/content/click/focus/text-change event গ্রহণের কনফিগারেশন যোগ করা হয়েছে।
- অন্য অ্যাপে গেলে Lily মাইক্রোফোন ছেড়ে দেয়; Lily-তে ফিরলেই নিজে থেকে মাইক্রোফোন দখল করে না—ব্যবহারকারীকে Voice আবার চালু করতে হয়।
- Coding Agent-এর Gemini HTTP সংযোগ সব অবস্থায় disconnect হয়; model cooldown map thread-safe করা হয়েছে; response parsing আরও নিরাপদ করা হয়েছে।
- আলাদা করে দেওয়া `build-site-skill-v1.0.0.zip`-এর skill ফাইলগুলো এই সোর্সের `skills/build-site/`-এ যুক্ত করা হয়েছে।
- এই প্যাকেজে CCTV-সংক্রান্ত কোনো source reference পাওয়া যায়নি; তাই অপসারণের মতো CCTV কোড ছিল না।

## Accessibility নিজে থেকে কেন বন্ধ হতে পারে
Android-এর Accessibility switch অপারেটিং সিস্টেমের নিয়ন্ত্রণে। অ্যাপ নিজে থেকে সেটি চালু রাখতে বা ব্যবহারকারীর অনুমতি ছাড়া পুনরায় চালু করতে পারে না। ফোনের Battery Saver, Auto-start/Background restriction, অ্যাপের Restricted Settings, OS update বা ব্যবহারকারীর switch পরিবর্তনের কারণে সার্ভিস বন্ধ হতে পারে। এই কোড status detection ও reconnect আচরণ উন্নত করে; Android-এর সিস্টেম-স্তরের বন্ধ হওয়া শতভাগ ঠেকানোর দাবি করে না।

## ফোনে সেটআপ
1. Lily AI-এর App info খুলে (যদি দেখায়) Restricted settings অনুমতি দিন।
2. Settings → Accessibility → Installed/Downloaded apps → Lily AI → On করুন।
3. Battery settings-এ Lily AI-কে Unrestricted/Don't optimize দিন, যদি ফোনে এই বিকল্প থাকে।
4. ফোনের নিজস্ব Auto-start/Background activity অনুমতি থাকলে Lily AI-কে অনুমতি দিন।
5. Accessibility বন্ধ হয়ে গেলে Lily-র Settings থেকে Accessibility settings খুলে আবার On করুন।

## যাচাইয়ের অবস্থা
এই ZIP-এর ফাইল-স্তরের পরিবর্তন করা হয়েছে। Android SDK/Gradle build এবং বাস্তব ফোনে Accessibility স্থায়িত্ব পরীক্ষা এই পরিবেশে সম্পন্ন হয়নি। তাই APK সফল build বা কয়েক দিন ধরে service চালু থাকার নিশ্চয়তা দেওয়া হচ্ছে না।
