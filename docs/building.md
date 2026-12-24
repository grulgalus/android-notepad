# Building
Termux: `pkg install openjdk-21 unzip`, install the Android SDK, then `bash build.sh`.
Other systems: Gradle 8.14.3, JDK 21, Android SDK 36+, then `gradle assembleDebug`.
GitHub Actions builds an APK on every push (`.github/workflows/build.yml`).
