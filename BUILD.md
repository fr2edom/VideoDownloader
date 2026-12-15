# Building VideoDownloader

## Requirements

- Linux (Ubuntu recommended)
- Git
- JDK 17
- Python 3.12
- Gradle 8.9
- Android SDK Command-line Tools
- Android SDK Platform 35
- Android Build Tools 35.0.0
- Internet connection

## Obtain source code

    git clone https://github.com/fr2edom/VideoDownloader.git
    cd VideoDownloader
    git checkout bf14a77

## Android SDK configuration

Set ANDROID_HOME to your Android SDK directory.
Add the SDK command-line tools to PATH.

Install required SDK packages:

    sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
    sdkmanager --licenses

## Debug build

    gradle :app:assembleDebug --no-daemon

Output:

    app/build/outputs/apk/debug/app-debug.apk

## Signed release build

Create your own signing keystore:

    keytool -genkeypair -storetype PKCS12 -keystore release.p12 -alias release -keyalg RSA -keysize 2048 -validity 10000

Configure signing:

    export RELEASE_KEYSTORE_PATH="$PWD/release.p12"
    export RELEASE_KEY_ALIAS="release"
    read -rs RELEASE_STORE_PASSWORD
    export RELEASE_STORE_PASSWORD

Build:

    gradle :app:assembleRelease --no-daemon

    unset RELEASE_STORE_PASSWORD

Output:

    app/build/outputs/apk/release/app-release.apk

Never commit private signing keys or passwords.

An APK signed with your own key cannot update
an installed APK signed with a different key.

## Dependencies

Dependencies are resolved by Gradle and Chaquopy.

- Android Gradle Plugin 8.7.3
- Chaquopy 17.2.0
- Python 3.12
- yt-dlp 2026.12.12

See THIRD_PARTY_NOTICES.md and docs/audit/
for dependency and license information.

## Automated builds

See:

- .github/workflows/build.yml
- .github/workflows/release.yml

## Reproducibility

These instructions describe the build procedure.
Byte-for-byte reproducibility has not been established.
