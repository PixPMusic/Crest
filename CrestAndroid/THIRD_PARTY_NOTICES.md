# Third-party notices for Crest

Crest for Android adapts the mobile interface to Jetpack Compose.

## Source and artwork

* [CrestMobile, CrestShared and CrestCore](https://github.com/crest-browser/Crest/tree/3e910926e3612946bde1beed927da0a6dc9e6d96) are copyright 2026 Paul Davis. This adaptation translates mobile UI design and selected behavior into Kotlin and Jetpack Compose. See [NOTICE](../NOTICE), [LICENSE](../LICENSE) (Mozilla Public License 2.0) and [TRADEMARKS.md](../TRADEMARKS.md).
* The JVM tests read [CrestCore Browser Data fixtures](https://github.com/crest-browser/Crest/tree/3e910926e3612946bde1beed927da0a6dc9e6d96/CrestCore/tests/CrestCore.Tests/Portability/Fixtures) directly from the repository, copyright 2026 Paul Davis, licensed under MPL 2.0. The separate example Space in the app uses public example and documentation sites.
* Allo 1.0.3 is copyright 2026 Josh Puckett and based on Inter, copyright 2016 The Inter Project Authors. The unmodified variable font is provided under SIL Open Font License 1.1. See AlloVariable-OFL.txt.
* The 38 heraldic designs by Lorc, Delapouite and Caro-Asercion are provided under [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/). See HeraldicArtworkCredits.txt for individual author credits, original links and upstream changes. This port rasterizes the templates to 256 pixel PNGs and applies Space colors at display time.
* The practice guide and search settings identify third-party services with the artwork included in CrestShared. Provider and service names and logos belong to their respective owners. Their use for identification in Crest implies no endorsement.
* The experimental Android launcher uses wave-and-sun artwork.

## Runtime

The Android build includes the .NET Native AOT runtime. See [DotNet-LICENSE.txt](../ThirdParty/DotNet-LICENSE.txt) for its MIT license and third-party notices.

## Android libraries

The following projects and their contributors provide code or icons under Apache License 2.0. See Apache-2.0.txt.

* Android Open Source Project and Google, [AndroidX](https://developer.android.com/jetpack/androidx), including Jetpack Compose, Material 3, Activity, Core, Lifecycle, WindowManager, SavedState and WebKit.
* Google, [Material Design Icons](https://github.com/google/material-design-icons).
* JetBrains and contributors, [Kotlin](https://github.com/JetBrains/kotlin) and [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines).
* Google and contributors, [Gson](https://github.com/google/gson).

Android System WebView and operating system services are provided by the device. No Apple frameworks, CloudKit SDK, Chromium binary, adblock-rust engine or downloaded model is bundled with this application.

The Gradle wrapper is provided by Gradle under Apache License 2.0.
