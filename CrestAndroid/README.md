# Crest for Android

This experimental Android client uses Kotlin, Jetpack Compose and Android System WebView. It runs on Android 9 and later. Use a current WebView with support for separate profiles to browse in isolated Spaces and private windows.

## Build

Install JDK 17, Android SDK 36, Build Tools 36.0.0, NDK 29.0.14206865 and the .NET SDK pinned in the repository. Set `ANDROID_HOME` and put `dotnet` on PATH. On Linux or macOS run `mise run android:check` from the repository root or run the following in this directory.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleLocal
```

The optimized development APK at `app/build/outputs/apk/local/app-local.apk` uses the local debug signing key. Gradle builds the NativeAOT and JNI libraries for arm64-v8a and x86_64 and packages the shared font and notices. Run `./gradlew :app:connectedDebugAndroidTest` on a dedicated emulator to exercise the native bridge, file transfers and profile isolation.

## Workspace

The Android view model holds the live UI session, including device settings, history and WebView controls. It submits ordinary workspace edits to CrestCore through JNI. The app saves the resulting checkpoint and device state together. Private windows and changes to their settings stay in memory until you leave Private Browsing. This port does not implement cross-device sync.

A primary Space and its Sub-Spaces share pinned tabs by default. Choose Settings → Spaces → Browsing → Separate Pinned Tabs to give each Space its own pins. Switching back to shared pins hides each Sub-Space’s local pins until you turn separation on again.

In Settings → Advanced, import a Crest Browser Data or Crest Spaces file or export a local Crest Spaces file. Imports create new copies. The transfer includes web tabs, folders, pins and compatible splits. It excludes history, credentials, cookies and private sessions.

Android handles public HTTP and HTTPS downloads through DownloadManager. The browser does not send profile cookies with these requests. Downloads that require sign-in can fail or return a login page.

See the [license](../LICENSE), [third-party credits](THIRD_PARTY_NOTICES.md) and [trademarks](../TRADEMARKS.md).
