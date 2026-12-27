plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.pauldavis.crest"
    compileSdk = 36
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.pauldavis.crest"
        minSdk = 28
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        targetSdk = 36
        versionCode = 1
        versionName = providers.gradleProperty("crestVersion").orNull
            ?: rootProject.file("../Config/Version.xcconfig").readLines()
                .first { it.startsWith("MARKETING_VERSION =") }.substringAfter('=').trim()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets["main"].apply {
        jniLibs.srcDir(layout.buildDirectory.dir("generated/crestNative"))
        assets.srcDir(layout.buildDirectory.dir("generated/crest/assets"))
        res.srcDir(layout.buildDirectory.dir("generated/crest/res"))
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("local") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.window:window:1.5.1")
    implementation("com.google.code.gson:gson:2.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(bom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

val bundleCrestResources by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("generated/crest"))
    into("assets") {
        from(rootProject.file("../CrestShared/Resources/Fonts/AlloVariable-OFL.txt"))
        from(rootProject.file("THIRD_PARTY_NOTICES.md"))
        from(rootProject.file("../ThirdParty/DotNet-LICENSE.txt"))
        from(rootProject.file("..")) { include("LICENSE", "NOTICE", "TRADEMARKS.md") }
    }
    into("res/font") {
        from(rootProject.file("../CrestShared/Resources/Fonts/AlloVariable.ttf"))
        rename { "allo.ttf" }
    }
}
val buildCrestCore by tasks.registering(Exec::class) {
    val output = layout.buildDirectory.dir("generated/crestNative")
    val sdk = androidComponents.sdkComponents.sdkDirectory
    inputs.files(rootProject.fileTree("../CrestCore") {
        include("src/**/*.cs", "src/**/*.csproj", "**/*.props", "**/*.targets", "global.json")
        exclude("**/bin/**", "**/obj/**")
    })
    inputs.files(rootProject.file("build-core.sh"), file("src/main/cpp/crest_jni.c"))
    inputs.property("ndk", android.ndkVersion)
    outputs.dir(output)
    commandLine("bash", rootProject.file("build-core.sh"), output.get().asFile,
        sdk.get().dir("ndk/${android.ndkVersion}").asFile)
}

tasks.named("preBuild").configure { dependsOn(bundleCrestResources, buildCrestCore) }
