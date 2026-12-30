#!/bin/sh
# আপনার আসল LicenseActivity.kt বসানোর পর প্রজেক্টের root ফোল্ডারে এটা চালান:  sh enable_license.sh
# এতে অ্যাপ খুললে আগে LicenseActivity আসবে (আগের মতো), তারপর MainActivity।
K=app/src/main/kotlin/com/lily/assistant
J=app/src/main/java/com/lily/assistant
if [ ! -f "$K/LicenseActivity.kt" ] && [ ! -f "$J/LicenseActivity.kt" ] && [ ! -f "$J/LicenseActivity.java" ]; then
  echo "আগে LicenseActivity.kt ফাইলটা $K ফোল্ডারে রাখুন।"; exit 1
fi
cp tools/AndroidManifest.license.xml app/src/main/AndroidManifest.xml
echo "লাইসেন্স চালু হয়েছে। এবার git add/commit/push করুন।"
