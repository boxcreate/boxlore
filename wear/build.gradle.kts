import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinCompose)
    alias(libs.plugins.kotlinSerialization)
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
    namespace = "cx.aswin.boxlore.wear"
    compileSdk = 37

    val localPropsFile = rootProject.file("local.properties")
    val localProps = Properties()
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { localProps.load(it) }
    }
    // The watch reaches the same API as the phone; the address comes from local.properties.
    val apiBaseUrl =
        localProps.getProperty("BOXLORE_API_BASE_URL")?.trim().orEmpty()
            .ifEmpty { localProps.getProperty("BOXCAST_API_BASE_URL")?.trim().orEmpty() }
    // The watch app must carry the phone app's signature, or the two cannot talk to each other.
    val phoneKeystore = rootProject.file("app/release.keystore")

    // The watch app is released with the phone app and carries its version name. Its version code is
    // the phone's plus a fixed offset: Google Play takes each code once per app, and the two share one.
    // Both are read from the phone app's build file, the only place a release changes.
    val phoneBuild = providers.fileContents(rootProject.layout.projectDirectory.file("app/build.gradle.kts")).asText.get()
    val phoneVersion = { pattern: String ->
        Regex(pattern, RegexOption.MULTILINE).find(phoneBuild)?.groupValues?.get(1) ?: error("app/build.gradle.kts: nothing matches $pattern")
    }
    val watchVersionCodeOffset = 1_000_000

    defaultConfig {
        applicationId = "cx.aswin.boxlore"
        minSdk = 33
        targetSdk = 36
        val phoneVersionCode = phoneVersion("""^\s*versionCode\s*=\s*(\d+)\s*$""").toInt()
        versionCode = watchVersionCodeOffset + phoneVersionCode
        // The release number the phone, the watch and the TV share, sent to the API as `build` in X-App-Client.
        buildConfigField("int", "BOXLORE_RELEASE_CODE", phoneVersionCode.toString())
        versionName = phoneVersion("""^\s*versionName\s*=\s*"([^"]+)"\s*$""")
        buildConfigField("String", "BOXLORE_API_BASE_URL", "\"$apiBaseUrl\"")
    }

    signingConfigs {
        if (phoneKeystore.exists()) {
            create("release") {
                storeFile = phoneKeystore
                storePassword = localProps.getProperty("KEY_STORE_PASSWORD")
                keyAlias = "upload"
                keyPassword = localProps.getProperty("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // en-XA (longer, accented text) and ar-XB (right to left) for layout checks: docs/i18n/TRANSLATING.md.
            isPseudoLocalesEnabled = true
            // `-Pwear.sample=true` builds a debug app that runs on sample shows.
            val sample = providers.gradleProperty("wear.sample").orNull == "true"
            buildConfigField("boolean", "WATCH_SAMPLE_DATA", sample.toString())
            // `-Pwear.phoneKey=true` signs the debug app with the phone app's key, so it can link with a
            // release build of the phone app on a real phone.
            if (providers.gradleProperty("wear.phoneKey").orNull == "true") {
                signingConfigs.findByName("release")?.let { signingConfig = it }
            }
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    androidResources {
        // The watch follows the watch's system language; this lists the languages it has (res/resources.properties).
        generateLocaleConfig = true
        localeFilters += listOf("en", "es", "pt-rBR", "de", "fr", "en-rXA", "ar-rXB")
    }

    lint {
        // Translations land after the strings move into resources; until then a missing one only warns.
        warning += "MissingTranslation"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        }
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
        }
    }
}

dependencies {
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)
    implementation(libs.androidx.wear.input)
    // The tile and the watch-face shortcut.
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.material3)
    implementation(libs.androidx.wear.complications.datasource)
    implementation(libs.androidx.concurrent.futures)

    implementation(projects.core.network)
    implementation(projects.core.model)
    // The format and connection the phone app and the watch app share.
    implementation(projects.core.wearlink)
    implementation(libs.play.services.wearable)
    // The phone's feed reader, so the watch sees new episodes as soon as the phone would.
    implementation(projects.core.rss)
    implementation(libs.retrofit)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.coil.compose)
    implementation(libs.androidx.palette.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.vintage.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotlinx.coroutines.test)
    // Dates format through android.icu, which Robolectric provides on the JVM.
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
