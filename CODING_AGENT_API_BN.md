# Coding Agent API Key (বাংলা)

Settings → Connections → Coding Agent API অংশে আলাদা Gemini API key দেওয়া যায়।

- আলাদা key দেওয়া থাকলে CodeAgent সেটিই ব্যবহার করে।
- ঘরটি খালি থাকলে বিদ্যমান Dual API slot থেকে Gemini key নেওয়া হয়।
- key Android app preferences-এ থাকে; source ZIP-এ কোনো secret key রাখা হয় না।
- এই Coding Agent implementation Gemini generateContent endpoint ব্যবহার করে; OpenRouter/Grok-এর key এখানে সরাসরি interchangeable নয়। সেগুলোর জন্য provider-compatible request adapter আলাদাভাবে প্রয়োজন।

কোনো API key source code বা ZIP-এ commit করবেন না। Android preferences production-grade secret vault নয়; উচ্চ নিরাপত্তার প্রয়োজনে Android Keystore-backed encryption/backend proxy ব্যবহার করুন।
