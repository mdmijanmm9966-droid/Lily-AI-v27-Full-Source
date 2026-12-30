#!/data/data/com.termux/files/usr/bin/bash
set -e

echo "=== [1/4] Installing Java 17, Gradle, Unzip, Wget ==="
pkg update -y
pkg install -y openjdk-17 unzip wget git

echo "=== [2/4] Setting up Gradle 8.9 ==="
mkdir -p ~/.gradle_8_9
if [ ! -f ~/.gradle_8_9/gradle-8.9/bin/gradle ]; then
    wget -O ~/.gradle_8_9/gradle-8.9-bin.zip https://services.gradle.org/distributions/gradle-8.9-bin.zip
    unzip -q ~/.gradle_8_9/gradle-8.9-bin.zip -d ~/.gradle_8_9/
fi

echo "=== [3/4] Setting up Android SDK Command Line Tools (if missing) ==="
export ANDROID_HOME=$HOME/android-sdk
mkdir -p $ANDROID_HOME/cmdline-tools
if [ ! -f $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager ]; then
    wget -O /tmp/cmdline-tools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
    unzip -q /tmp/cmdline-tools.zip -d /tmp/cmdline-extracted
    mv /tmp/cmdline-extracted/cmdline-tools $ANDROID_HOME/cmdline-tools/latest
    rm -rf /tmp/cmdline-tools.zip /tmp/cmdline-extracted
fi

export PATH=$PATH:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools
yes | sdkmanager --licenses >/dev/null 2>&1 || true
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

echo "sdk.dir=$ANDROID_HOME" > local.properties

echo "=== [4/4] Building Lily AI APK ==="
~/.gradle_8_9/gradle-8.9/bin/gradle assembleDebug --no-daemon --stacktrace

cp app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/Lily_AI.apk
echo "=== DONE! APK saved to /sdcard/Download/Lily_AI.apk ==="
