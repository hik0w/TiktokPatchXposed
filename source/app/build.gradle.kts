plugins {
    alias(libs.plugins.android.application)
}

// Optional Android UI tests. Normal builds and unit tests need no simulated Android image.
val settingsUiTests = providers.gradleProperty("settingsUiTests").orNull == "true"
// An optional distribution ID can be supplied at build time.
val releaseApplicationId = providers.gradleProperty("releaseApplicationId")

android {
    namespace = "com.golda.patchertiktok"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.golda.patchertiktok"
        minSdk = 27
        targetSdk = 36
        versionCode = 55
        versionName = "4.6.0"
    }
    buildFeatures {
        buildConfig = true
    }
    androidResources {
        // UI strings live in code; only the LSPosed description is localized as a resource.
        localeFilters += listOf("en", "ru", "uk", "be", "de", "es", "pt", "fr", "it", "pl", "tr", "in", "ar", "zh")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Distribution is signed offline. CI must never substitute a developer's debug key.
            signingConfig = null
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    if (settingsUiTests) {
        sourceSets.getByName("test").java.srcDir("src/settingsUiTest/java")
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

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    if (releaseApplicationId.isPresent) {
        val id = releaseApplicationId.get()
        require(id.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+"))
                && !id.endsWith(".preview") && id !in setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")) {
            "Expected the distribution application ID, separate from test builds and TikTok."
        }
        variant.applicationId.set(id)
    }
}

dependencies {
    testImplementation(libs.junit)
    // The local Android stub jar has no working JSONObject on a desktop JVM.
    testImplementation(libs.json)
    if (settingsUiTests) {
        testImplementation(libs.robolectric)
    }
    compileOnly(libs.libxposed.api)
    compileOnly(files("libs/xposed-api-82.jar"))
}

if (settingsUiTests) {
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        systemProperty("maven.repo.local", File(gradle.gradleUserHomeDir, "robolectric"))
        systemProperty("settings.screens", layout.buildDirectory.dir("reports/" + when (name) {
            "testReleaseUnitTest" -> "release-ui"
            "testDebugUnitTest" -> "debug-ui"
            else -> "settings-ui"
        }).get().asFile)
        maxHeapSize = "1536m"
    }
}
