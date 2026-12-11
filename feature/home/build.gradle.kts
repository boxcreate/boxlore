plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.kotlinCompose)
    alias(libs.plugins.kover)
    alias(libs.plugins.roborazzi)
}

val mockitoAgent: Configuration by configurations.creating

kover {
    currentProject {
        createVariant("merged") {
            add("debug")
        }
    }
}

// Roborazzi goldens live at the repo root so they read as reviewable app baselines.
// Paired with `roborazzi.record.filePathStrategy` in gradle.properties, the short
// names passed to captureRoboImage() resolve directly under screenshots/baselines/.
roborazzi {
    outputDir.set(rootProject.layout.projectDirectory.dir("screenshots/baselines"))
}

android {
    namespace = "cx.aswin.boxlore.feature.home"
    // compileSdk 37: keep AAR metadata aligned with Compose / core deps
    compileSdk = 37

    defaultConfig {
        minSdk = 31
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures {
        compose = true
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
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.useJUnitPlatform()
            // Mockito's inline mock maker loads as an agent at start-up: attaching it mid-run can fail
            // once Robolectric's native graphics threads are up.
            val agent: FileCollection = mockitoAgent
            it.jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${agent.singleFile.absolutePath}") })
        }
    }

    packaging {
        resources {
            // okhttp-coroutines + jspecify both ship this OSGi manifest path
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.domain)
    implementation(projects.core.catalog)
    implementation(projects.core.downloads)
    implementation(projects.core.playback)
    implementation(projects.core.network)
    implementation(projects.core.designsystem)
    implementation(projects.core.analytics)
    implementation(projects.core.ranking)
    implementation(projects.core.rss)

    implementation(libs.androidx.core.ktx)
    // Marquee's frosted top bar blurs the live page behind it, as the floating nav bar's blur does.
    implementation(libs.haze)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // UI
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.coil.compose)
    // Campaign logo and hero animations; the same Lottie the app already ships for Settings.
    implementation(libs.lottie.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Media3
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.session)

    testImplementation(projects.core.testing)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.vintage.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation("org.mockito:mockito-core:5.14.2")
    mockitoAgent("org.mockito:mockito-core:5.14.2") { isTransitive = false }
    // Roborazzi / Compose preview host for JVM screenshot tests.
    debugImplementation(libs.androidx.ui.test.manifest)
}
