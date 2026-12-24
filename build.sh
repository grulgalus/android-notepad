#!/usr/bin/env bash
# Spusť: bash build.sh   (Termux, JDK 21 doporučeno)
set -e
cd "$(dirname "$0")"
GV=8.14.3

# 1) Java 21/17 (Gradle 8.14 neumí Javu 25)
for j in "$PREFIX/lib/jvm/java-21-openjdk" "$PREFIX/lib/jvm/java-17-openjdk"; do
  if [ -d "$j" ]; then export JAVA_HOME="$j"; export PATH="$j/bin:$PATH"; break; fi
done
java -version 2>&1 | head -1
if java -version 2>&1 | grep -q '"2[2-9]'; then
  echo "Mas moc novou Javu. Spust: pkg install openjdk-21"; exit 1
fi

# 2) Android SDK
SDK=""
if [ -f local.properties ]; then SDK=$(sed -n 's/^sdk.dir=//p' local.properties); fi
if [ ! -d "$SDK/platforms" ]; then
  SDK=""
  for d in "$ANDROID_HOME" "$ANDROID_SDK_ROOT" "$HOME/android-sdk" "$HOME/Android/Sdk" "$HOME/android-sdk-linux" "$PREFIX/share/android-sdk"; do
    if [ -n "$d" ] && [ -d "$d/platforms" ]; then SDK="$d"; break; fi
  done
fi
if [ -z "$SDK" ]; then echo "Nenasel jsem Android SDK. Nastav: export ANDROID_HOME=/cesta/k/sdk"; exit 1; fi
echo "sdk.dir=$SDK" > local.properties
API=$(ls "$SDK/platforms" | sed 's/android-//; s/\..*//' | grep -E '^[0-9]+$' | sort -n | tail -1)
# knihovny vyžadují compileSdk >= 36; chybějící platformu si Gradle stáhne sám
if [ -z "$API" ] || [ "$API" -lt 36 ]; then API=36; fi
echo "SDK: $SDK, platforma: android-$API"

# 3) aapt2 z Termuxu
AAPT=""
if command -v aapt2 >/dev/null; then AAPT="-Pandroid.aapt2FromMavenOverride=$(command -v aapt2)"; fi

# 4) Gradle: wrapper, nebo stažená distribuce
if [ -f gradlew ] && [ -f gradle/wrapper/gradle-wrapper.jar ]; then
  GRADLE="sh gradlew"
else
  BIN=$(ls -d "$HOME"/.gradle/wrapper/dists/gradle-$GV-bin/*/gradle-$GV/bin/gradle 2>/dev/null | head -1 || true)
  if [ -z "$BIN" ]; then
    DIST="$HOME/.gradle-dist"; mkdir -p "$DIST"
    if [ ! -x "$DIST/gradle-$GV/bin/gradle" ]; then
      command -v unzip >/dev/null || pkg install -y unzip
      echo "Stahuji Gradle $GV..."
      curl -L -o "$DIST/g.zip" "https://services.gradle.org/distributions/gradle-$GV-bin.zip"
      unzip -q -o "$DIST/g.zip" -d "$DIST"; rm -f "$DIST/g.zip"
    fi
    BIN="$DIST/gradle-$GV/bin/gradle"
  fi
  GRADLE="sh $BIN"
fi

# 5) Build
sh tools/fetch-pyodide.sh || echo "Pyodide se nestahl, Python pluginy nebudou fungovat"
$GRADLE assembleDebug -Psdk="$API" $AAPT --console=plain

APK=app/build/outputs/apk/debug/app-debug.apk
if [ -d /storage/emulated/0/Download ]; then
  cp "$APK" /storage/emulated/0/Download/Notepad-debug.apk
  echo "HOTOVO: Stazene/Notepad-debug.apk (starou verzi nejdriv odinstaluj)"
else
  echo "HOTOVO: $APK"
fi
