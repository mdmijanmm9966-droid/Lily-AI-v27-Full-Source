# Lily AI – Friend Circle, Voice এবং Admin Studio

## এই সংস্করণে যুক্ত কোড
- Admin PIN: প্রথমবার user-defined PIN; salted SHA-256 digest local preferences-এ রাখা হয়; পাঁচবার ভুল PIN-এর পর screen session lock হয়।
- Page Studio: custom HTML editor, preview, previous-version backup এবং restore।
- Friend Circle signaling client: WSS/WS connection, user ID, optional bearer token, private invite, group-room join এবং event log।
- WebRTC audio peer: audio track, offer/answer SDP এবং ICE candidate exchange-এর ভিত্তি।
- GitHub Actions: debug build এবং optional secrets-based signed release build।

## External services required
Friend Circle-এ connect করার জন্য compatible signaling server আবশ্যক। Server-কে `presence`, `private_invite`, `join_group`, `offer`, `answer`, `ice` messages authenticate করে সঠিক user/room-এ relay করতে হবে। Production deployment-এ TLS (`wss://`), account registration, authorization, rate limiting, TURN server, push notification, block/report controls এবং data-retention policy যোগ করতে হবে।

## Group voice status
বর্তমান client group room-এ join request পাঠায়, participant list পেলে প্রত্যেক peer-এর সঙ্গে আলাদা WebRTC audio connection তৈরি করে এবং participant leave করলে সংশ্লিষ্ট peer বন্ধ করে। এটি mesh topology; সদস্য সংখ্যা বেশি হলে bandwidth ও battery দ্রুত বাড়তে পারে। TURN relay, server-side room moderation, reconnect, permission flow এবং real-device tests এখনো বাকি।

## Voice interruption status
বিদ্যমান Gemini Live audio pipeline রাখা হয়েছে এবং mic gate-এর default বদলানো হয়েছে। প্রকৃত barge-in quality, echo cancellation, VAD thresholds, playback cancellation এবং Bluetooth routing ডিভাইসে পরীক্ষা করতে হবে। তাই natural real-time interruption সম্পূর্ণ নিশ্চিত বলা হচ্ছে না।

## APK rebuild/sign
GitHub Actions source push/dispatch-এ debug APK বানায়। Release signing কেবল user-owned keystore এবং GitHub Secrets configure করার পরে হবে। Android app নিজে নিজের installed APK-কে নিরাপদে source থেকে rebuild/sign করে replace করতে পারে না।

## Signaling server deploy (Node.js 20+)
1. `server/` folder একটি Linux/VPS/Node host-এ upload করুন।
2. `npm install` চালান।
3. প্রতিটি সদস্যের জন্য আলাদা দীর্ঘ random token তৈরি করে environment variable দিন, যেমন `LILY_TOKENS="mizan:LONG_RANDOM_TOKEN_1,shanto:LONG_RANDOM_TOKEN_2"`।
4. `npm start` চালান; reverse proxy দিয়ে TLS terminate করে `wss://your-domain/` endpoint প্রকাশ করুন।
5. প্রত্যেক সদস্যকে তার নিজস্ব User ID ও token দিন। Token অ্যাপে স্থায়ীভাবে save হয় না; সংযোগের সময় লিখতে হয়।

Server protocol: `presence`, `online_list`, `private_invite`, `join_group`, `leave_group`, `group_participants`, `offer`, `answer`, `ice`, `hangup`। Server শুধু signaling relay করে; audio stream WebRTC peer-to-peer চলে। NAT/firewall-এর কারণে সরাসরি সংযোগ না হলে TURN server configure করে client-এর ICE server list-এ যোগ করতে হবে।
