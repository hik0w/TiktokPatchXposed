plugins {
    alias(libs.plugins.android.application)
}

// Opt in to the Android UI suite without loading emulator images for ordinary builds.
val settingsUiTests = providers.gradleProperty("settingsUiTests").orNull == "true"

android {
    namespace = "com.golda.patchertiktok"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.golda.patchertiktok"
        minSdk = 27
        targetSdk = 36
        versionCode = 54
        versionName = "4.5.0"
    }
    buildFeatures {
        buildConfig = true
    }
    androidResources {
        // UI strings live in code; only the LSPosed description is localized as a resource.
        localeFilters += listOf("en", "ru", "uk", "be", "de", "es", "pt", "fr", "it", "pl", "tr", "in", "ar")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    if (settingsUiTests) {
        sourceSets.getByName("testDebug").java.srcDir("src/settingsUiTest/java")
        testOptions.unitTests.isIncludeAndroidResources = true
    }
    packaging {
        // META-INF/xposed/* is the modern module descriptor and must stay in the APK.
        resources.excludes += listOf("META-INF/*", "META-INF/androidx/**", "META-INF/com/**", "kotlin/**", "**.properties")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    lint {
        // ModSettingsActivity is created by the hook inside TikTok, not from this manifest.
        disable += "Instantiatable"
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.json)
    if (settingsUiTests) testImplementation(libs.robolectric)
    compileOnly(libs.libxposed.api)
    compileOnly(files("libs/xposed-api-82.jar"))
}

if (settingsUiTests) {
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        systemProperty("maven.repo.local", File(gradle.gradleUserHomeDir, "robolectric"))
        maxHeapSize = "1536m"
    }
}
