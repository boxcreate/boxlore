import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.googleServices)
    alias(libs.plugins.firebaseCrashlytics)
    alias(libs.plugins.kotlinCompose)
    alias(libs.plugins.dependencyGuard)
    alias(libs.plugins.kover)
}

kover {
    currentProject {
        createVariant("merged") {
            add("debug")
        }
    }
}

android {
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.useJUnitPlatform()
        }
    }
    namespace = "cx.aswin.boxlore"
    compileSdk = 37

    // Load local.properties globally for the android block
    val localPropsFile = rootProject.file("local.properties")
    val localProps = Properties()
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { localProps.load(it) }
    }

    fun Properties.dual(newKey: String, oldKey: String,): String {
        val newest = getProperty(newKey)?.trim().orEmpty()
        if (newest.isNotEmpty()) return newest
        return getProperty(oldKey, "") ?: ""
    }

    val resolvedApiBaseUrl = localProps.dual("BOXLORE_API_BASE_URL", "BOXCAST_API_BASE_URL")
    val resolvedPublicKey = localProps.dual("BOXLORE_PUBLIC_KEY", "BOXCAST_PUBLIC_KEY")
    // Optional debug-only App Check debug secret (a UUID registered in the Firebase console).
    val resolvedAppCheckDebugSecret =
        localProps
            .getProperty("BOXLORE_APPCHECK_DEBUG_SECRET")
            ?.trim()
            ?.filter { it.isLetterOrDigit() || it == '-' }
            .orEmpty()
    val resolvedCastReceiverId =
        localProps
            .getProperty("BOXLORE_CAST_RECEIVER_ID")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "2518A753"

    defaultConfig {
        applicationId = "cx.aswin.boxlore"
        minSdk = 31
        targetSdk = 37
        versionCode = 35
        versionName = "0.0.35"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // Prefer BOXLORE_* local.properties keys; fall back to BOXCAST_* for existing setups.
        buildConfigField("String", "BOXLORE_API_BASE_URL", "\"$resolvedApiBaseUrl\"")
        buildConfigField("String", "BOXLORE_PUBLIC_KEY", "\"$resolvedPublicKey\"")
        buildConfigField("String", "BOXCAST_API_BASE_URL", "\"$resolvedApiBaseUrl\"")
        buildConfigField("String", "BOXCAST_PUBLIC_KEY", "\"$resolvedPublicKey\"")
        buildConfigField("String", "BOXLORE_CAST_RECEIVER_ID", "\"$resolvedCastReceiverId\"")
        buildConfigField("String", "POSTHOG_API_KEY", "\"${localProps.getProperty("posthog.apiKey", "")}\"")
        buildConfigField("String", "POSTHOG_HOST", "\"${localProps.getProperty("posthog.host", "")}\"")
        buildConfigField("boolean", "BOXLORE_ISOLATED_TESTS", "false")
        buildConfigField("boolean", "BOXLORE_DIRECT_UPDATES", "true")
        buildConfigField("String", "BOXLORE_UPDATE_MANIFEST_URL", "\"https://github.com/boxcreate/boxlore/releases/latest/download/update.json\"")
    }

    signingConfigs {
        create("release") {
            storeFile = file("release.keystore")
            storePassword = localProps.getProperty("KEY_STORE_PASSWORD")
            keyAlias = "upload"
            keyPassword = localProps.getProperty("KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "BOXLORE_APPCHECK_DEBUG_SECRET", "\"$resolvedAppCheckDebugSecret\"")
            // en-XA (longer, accented text) and ar-XB (right to left) for layout checks: docs/i18n/TRANSLATING.md.
            isPseudoLocalesEnabled = true
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("updateTest") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            buildConfigField("boolean", "BOXLORE_ISOLATED_TESTS", "true")
            buildConfigField("String", "BOXLORE_UPDATE_MANIFEST_URL", "\"http://127.0.0.1:8765/update.json\"")
            versionNameSuffix = "-test"
        }
        create("playRelease") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            buildConfigField("boolean", "BOXLORE_DIRECT_UPDATES", "false")
        }
    }

    sourceSets {
        getByName("debug") {
            kotlin.srcDir("src/direct/java")
            manifest.srcFile("src/direct/AndroidManifest.xml")
        }
        getByName("release") {
            kotlin.srcDir("src/direct/java")
            manifest.srcFile("src/direct/AndroidManifest.xml")
        }
        getByName("updateTest") {
            kotlin.srcDir("src/direct/java")
            kotlin.srcDir("src/release/java")
        }
        getByName("playRelease") {
            kotlin.srcDir("src/release/java")
        }
    }

    androidResources {
        // The system's per-app language list (Android 13+) comes from the languages in res/;
        // res/resources.properties names the language of the unqualified values/ folder.
        generateLocaleConfig = true
        // Keep only boxlore's own languages from libraries, so a screen never mixes in a language
        // boxlore isn't translated into. The pseudo-locales exist only in debug builds.
        localeFilters += listOf("en", "es", "pt-rBR", "de", "fr", "en-rXA", "ar-rXB")
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
        disable += "NullSafeMutableLiveData"
        // Translations land after the strings move into resources; until then a missing one only warns.
        warning += "MissingTranslation"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        jvmToolchain(17)
        compilerOptions {
            jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

dependencyGuard {
    configuration("releaseRuntimeClasspath")
}

dependencies {
    // Core Modules
    implementation(projects.core.designsystem)
    implementation(projects.core.domain)
    implementation(projects.core.catalog)
    implementation(projects.core.downloads)
    implementation(projects.core.playback)
    implementation(projects.core.model)
    implementation(projects.core.network)
    implementation(projects.core.analytics)
    implementation(projects.core.ranking)
    implementation(libs.androidx.media3.cast)
    implementation(libs.androidx.media3.session)
    implementation(projects.core.rss)
    implementation(projects.core.support)
    implementation(projects.core.wearlink)
    implementation(libs.play.services.wearable)
    implementation(projects.feature.home)
    implementation(projects.feature.settings)
    implementation(project(":feature:player"))
    implementation(project(":feature:info"))
    implementation(project(":feature:explore"))
    implementation(project(":feature:library"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:briefing"))
    implementation(project(":feature:widgets"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    // Blur behind the floating navigation bar only (Settings > Appearance).
    implementation(libs.haze)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.google.material)

    // Expressive additions
    implementation(libs.androidx.material3.adaptive)
    implementation(libs.androidx.window)
    implementation(libs.androidx.palette.ktx)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Image Loading
    implementation(libs.coil.compose)

    // Networking
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.kotlinx.serialization.json)

    // Firebase
    implementation(platform(libs.firebase.bom))

    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.database)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.appcheck.playintegrity)
    // Origin-restricted JavaScript bridge for the Turnstile step-up page.
    implementation("androidx.webkit:webkit:1.14.0")
    debugImplementation(libs.firebase.appcheck.debug)

    // Credentials / Google Sign-In
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // WorkManager
    implementation(libs.androidx.work.runtime)

    // PostHog
    implementation(libs.posthog.android)

    // Play Core
    implementation("com.google.android.play:review:2.0.2")
    implementation("com.google.android.play:review-ktx:2.0.2")
    implementation("com.google.android.play:app-update:2.1.0")
    implementation("com.google.android.play:app-update-ktx:2.1.0")

    // Tests
    testImplementation(projects.core.testing)
    testImplementation(libs.junit)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.vintage.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.turbine)
    testImplementation(libs.okhttp.mockwebserver)
    // Home's campaign logo art carries a Lottie composition; shell tests build one with a still only.
    testImplementation(libs.lottie.compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.work:work-testing:${libs.versions.work.get()}")
    implementation(projects.feature.history)
    implementation(projects.core.auth)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

androidComponents {
    onVariants(selector().withBuildType("updateTest")) { variant ->
        providers.gradleProperty("boxloreUpdateTestVersionCode").orNull?.toInt()?.let { code ->
            require(code > 0)
            variant.outputs.forEach { it.versionCode.set(code) }
        }
    }
}

tasks.matching { it.name == "uploadCrashlyticsMappingFileUpdateTest" }.configureEach {
    enabled = false
}
