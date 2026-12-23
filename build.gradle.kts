import io.gitlab.arturbosch.detekt.Detekt
import org.jlleitschuh.gradle.ktlint.KtlintExtension

// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    repositories {
        google()
        // The same order as pluginManagement in settings.gradle.kts: Google's Maven Central mirror, then the Plugin Portal.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        gradlePluginPortal()
    }
    dependencies {
        // AGP 9 built-in Kotlin defaults to KGP 2.2.10; pin the catalog Kotlin version.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    }
}

plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.firebaseCrashlytics) apply false
    alias(libs.plugins.kotlinCompose) apply false
    alias(libs.plugins.kover)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.dependencyGuard) apply false
}

fun Project.configureKtlint() {
    extensions.configure<KtlintExtension>("ktlint") {
        android.set(true)
        outputToConsole.set(true)
        filter {
            exclude("**/build/**", "**/generated/**")
        }
    }
}

configureKtlint()

// Files outside their own module that tests read from disk. They are test inputs, so a cached pass is never
// reused after one of them changes: the repository-wide guards run whenever the code they guard does.
val repositorySources =
    fileTree(rootDir) {
        include("*.gradle.kts", "docs/**")
        subprojects.filter { it.buildFile.isFile }.forEach { module ->
            val folder = module.projectDir.toRelativeString(rootDir)
            include("$folder/build.gradle.kts", "$folder/README.md", "$folder/src/**")
        }
        // A local checkout of the website, not part of this repository.
        exclude("docs/web/**")
    }
val listenerAppSources =
    fileTree(rootDir) { include("app/src/main/**/*.kt", "core/*/src/main/**/*.kt", "feature/*/src/main/**/*.kt") }
val databaseSchemas = fileTree("core/database/schemas")
val phoneAppDeclarations = files("app/build.gradle.kts", "app/src/main/AndroidManifest.xml")
val filesTestsReadElsewhere =
    mapOf(
        ":core:testing" to repositorySources,
        ":core:analytics" to repositorySources,
        ":app" to listenerAppSources,
        ":core:database" to databaseSchemas,
        ":core:catalog" to databaseSchemas,
        ":wear" to phoneAppDeclarations,
        ":tv" to phoneAppDeclarations,
    )

subprojects {
    if (buildFile.isFile) {
        apply(plugin = "org.jlleitschuh.gradle.ktlint")
        configureKtlint()
    }
    tasks.withType<Test>().configureEach {
        // Robolectric downloads its Android runtimes itself, by default from Maven Central, which refuses
        // busy CI runners; use the mirror the build uses.
        systemProperty("robolectric.dependency.repo.id", "MavenCentralMirror")
        systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        // Some tests read the module's own manifest, resources or sources from disk.
        inputs
            .files(this@subprojects.fileTree("src/main"))
            .withPropertyName("moduleFiles")
            .withPathSensitivity(PathSensitivity.RELATIVE)
        inputs
            .files(listOfNotNull(filesTestsReadElsewhere[this@subprojects.path]))
            .withPropertyName("repositoryFiles")
            .withPathSensitivity(PathSensitivity.RELATIVE)

        val phoneGoldens = providers.gradleProperty("phoneGoldens")
        val tabletCaptures = providers.gradleProperty("tabletCaptures")
        require(!phoneGoldens.isPresent || !tabletCaptures.isPresent) { "Select phone verification or tablet captures, not both" }
        if (phoneGoldens.isPresent) {
            require(phoneGoldens.get() in setOf("record", "verify")) {
                "Use -PphoneGoldens=record or -PphoneGoldens=verify"
            }
            systemProperty("boxlore.phoneGoldens", phoneGoldens.get())
            systemProperty("boxlore.projectRoot", rootProject.projectDir.absolutePath)
            outputs.upToDateWhen { false }
        } else if (tabletCaptures.isPresent) {
            require(tabletCaptures.get() in setOf("before", "after", "audit")) { "Use -PtabletCaptures=before, after or audit" }
            systemProperty("boxlore.tabletCaptures", tabletCaptures.get())
            systemProperty("boxlore.projectRoot", rootProject.projectDir.absolutePath)
            // -PauditSizes=412x915,915x412-insets keeps only the named audit captures.
            providers.gradleProperty("auditSizes").orNull?.let { systemProperty("boxlore.auditSizes", it) }
            outputs.upToDateWhen { false }
        } else {
            exclude("**/*PhoneGoldenTest*")
            exclude("**/*AuditCaptureTest*")
        }
    }
    // Library unit tests get en-XA and ar-XB resources too, so audit captures show pseudo-locale text.
    plugins.withId("com.android.library") {
        extensions.configure<com.android.build.api.dsl.LibraryExtension>("android") {
            buildTypes.getByName("debug").isPseudoLocalesEnabled = true
        }
    }
}

dependencies {
    // Merged coverage for max-coverage gate (see docs/TESTING.md).
    kover(projects.core.catalog)
    kover(projects.core.domain)
    kover(projects.feature.home)
    kover(projects.feature.settings)
    kover(projects.core.analytics)
    kover(projects.core.rss)
    kover(projects.core.downloads)
    kover(projects.core.playback)
    kover(projects.core.ranking)
    kover(projects.core.prefs)
    kover(projects.core.network)
    kover(projects.core.database)
    kover(projects.core.model)
    kover(projects.feature.info)
    kover(projects.feature.explore)
    kover(projects.feature.library)
        kover(projects.feature.history)
        kover(projects.core.auth)
    kover(projects.core.support)
    kover(projects.feature.onboarding)
    kover(projects.feature.briefing)
    kover(projects.feature.widgets)
    kover(projects.feature.player)
    kover(projects.app)
}

kover {
    // Root has no Android sources; map each dependency's debug into a shared report variant.
    currentProject {
        createVariant("merged") {
            add("debug", optional = true)
        }
    }
    reports {
        filters {
            excludes {
                // Generated / Android glue — keep the gate focused on app logic.
                androidGeneratedClasses()
                classes(
                    "*.BuildConfig",
                    "*.R",
                    "*.R$*",
                    "*.databinding.*",
                    // Irreducible Media3 / Auto orchestration — policy unit tests only.
                    "cx.aswin.boxlore.core.playback.PlaybackRepository",
                    "cx.aswin.boxlore.core.playback.PlaybackRepository$*",
                    "cx.aswin.boxlore.core.playback.service.*",
                    "cx.aswin.boxlore.core.playback.service.auto.*",
                    // Application / Activity glue — excluded from line gate.
                    "cx.aswin.boxlore.BoxLoreApplication",
                    "cx.aswin.boxlore.BoxLoreApplication$*",
                    "cx.aswin.boxlore.MainActivity",
                    "cx.aswin.boxlore.MainActivity$*",
                    // :app Compose nav / FCM / survey chrome — excluded from line gate.
                    "cx.aswin.boxlore.navigation.*",
                    "cx.aswin.boxlore.ui.*",
                    "cx.aswin.boxlore.fcm.*",
                    "cx.aswin.boxlore.surveys.*",
                )
                annotatedBy(
                    "androidx.compose.runtime.Composable",
                    "androidx.compose.ui.tooling.preview.Preview",
                )
            }
        }
        variant("merged") {
            verify {
                // Max-coverage ratchet: 40 → 45 → 55 → 70 → 80 (see docs/TESTING.md).
                // Measured ≈47.9% with current hermetic suites; lock 45 with headroom.
                rule("Merged line coverage (max-coverage gated modules)") {
                    minBound(45)
                }
            }
        }
    }
}

val detektSourceDirs =
    subprojects
        .flatMap { subproject ->
            listOf(
                "src/main/java",
                "src/main/kotlin",
                "src/test/java",
                "src/test/kotlin",
                "src/upgradeFixtures/java",
                "src/androidTest/java",
                "src/androidTest/kotlin",
            ).map { subproject.file(it) }
        }.filter { it.exists() }

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(files("config/detekt/detekt.yml"))
    baseline = file("config/detekt/baseline.xml")
    source.setFrom(detektSourceDirs)
}

tasks.withType<Detekt>().configureEach {
    jvmTarget = "17"
    include("**/*.kt")
    exclude("**/build/**", "**/generated/**")
    reports {
        xml.required.set(true)
        html.required.set(true)
        txt.required.set(false)
        sarif.required.set(true)
        md.required.set(false)
    }
}
