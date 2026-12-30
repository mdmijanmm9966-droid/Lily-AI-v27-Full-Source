#!/bin/sh
# Lili: ইন্সটল স্ক্রিপ্ট। রিপোর রুট ফোল্ডারে (যেখানে app ফোল্ডার আছে) চালান:  sh install_lili.sh
# ZIP আনজিপ করার পরে এটা চালাতে হবে। এটা build.gradle এ দরকারি লাইব্রেরি যোগ করে আর কী কী নেই দেখায়।

if [ ! -d app/src/main ]; then
  echo "❌ এই স্ক্রিপ্ট রিপোর রুট ফোল্ডারে চালান (যেখানে app ফোল্ডার আছে)"
  exit 1
fi

echo "== ১) জরুরি ফাইল আছে কি না"
check() { # $1 = বর্ণনা, $2 = সংখ্যা
  if [ "$2" -gt 0 ]; then echo "  ✅ $1"; else echo "  ❌ নেই: $1"; MISSING=1; fi
}
MISSING=0
check "LicenseActivity (লাইসেন্স কি স্ক্রিন)" "$(grep -rl 'class LicenseActivity' app/src/main 2>/dev/null | wc -l)"
check "আইকন ic_launcher_la" "$(find app/src/main/res -name 'ic_launcher_la.*' 2>/dev/null | wc -l)"
check "app/build.gradle" "$(ls app/build.gradle app/build.gradle.kts 2>/dev/null | wc -l)"
check "settings.gradle" "$(ls settings.gradle settings.gradle.kts 2>/dev/null | wc -l)"
check "GitHub Actions workflow (.github/workflows)" "$(ls .github/workflows/*.yml .github/workflows/*.yaml 2>/dev/null | wc -l)"
if [ "$MISSING" = "1" ]; then
  echo "  ⚠ ❌ দেখানো ফাইলগুলো আপনার GitHub রিপোতে আগে থেকে থাকার কথা। না থাকলে আমাকে জানান।"
fi

echo "== ২) build.gradle এ লাইব্রেরি"
GR=""
[ -f app/build.gradle ] && GR=app/build.gradle
[ -z "$GR" ] && [ -f app/build.gradle.kts ] && GR=app/build.gradle.kts
if [ -z "$GR" ]; then
  echo "  ❌ app/build.gradle পাওয়া যায়নি, নিচের লাইনগুলো হাতে dependencies { } এ বসান:"
  echo "     media3-exoplayer:1.4.1, media3-exoplayer-rtsp:1.4.1, mlkit face-detection:16.1.6"
else
  add_dep() {
    g=$(echo "$1" | cut -d: -f1,2)
    if grep -q "$g" "$GR"; then
      echo "  ✅ আগে থেকে আছে: $g"
    else
      case "$GR" in
        *.kts) line="    implementation(\"$1\")" ;;
        *)     line="    implementation '$1'" ;;
      esac
      sed -i "0,/^dependencies *{/s//dependencies {\n$line/" "$GR"
      echo "  ➕ যোগ হলো: $1"
    fi
  }
  add_dep "androidx.media3:media3-exoplayer:1.4.1"
  add_dep "androidx.media3:media3-exoplayer-rtsp:1.4.1"
  add_dep "com.google.mlkit:face-detection:16.1.6"
  add_dep "androidx.core:core:1.12.0"
fi

echo "== ৩) আপডেটের লিংক"
UM=app/src/main/kotlin/com/lily/assistant/UpdateManager.kt
URL=$(git config --get remote.origin.url 2>/dev/null)
BR=$(git rev-parse --abbrev-ref HEAD 2>/dev/null)
[ "$BR" = "HEAD" ] && BR=apk-build
SLUG=$(echo "$URL" | sed -E 's#^.*github\.com[:/]##; s#\.git$##')
if grep -q "__VERSION_URL__" "$UM" && echo "$SLUG" | grep -q "/"; then
  RAW="https://raw.githubusercontent.com/$SLUG/${BR:-main}/version.json"
  sed -i "s#__VERSION_URL__#$RAW#" "$UM"
  echo "  ✅ আপডেটের লিংক সেট: $RAW"
else
  echo "  ℹ আপডেটের লিংক সেট হয়নি। UpdateManager.kt এ __VERSION_URL__ এর জায়গায় version.json এর raw লিংক বসান।"
fi

echo
echo "== শেষ। এখন GitHub এ পাঠান:"
echo "   git add -A"
echo "   git commit -m \"Lily: secure source update\""
echo "   git push"
