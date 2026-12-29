plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.professorengineergit.tentako"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.professorengineergit.tentako"
        minSdk = 24
        targetSdk = 36
        versionCode = 37
        versionName = "1.10.0"
        buildConfigField("String", "GITHUB_CLIENT_ID", "\"${providers.gradleProperty("tentako.githubClientId").getOrElse("")}\"")
    }

    flavorDimensions += "store"
    productFlavors {
        // fdroid stays free of proprietary libs; Play-only stuff goes in the play flavor
        create("fdroid") { dimension = "store"; buildConfigField("boolean", "SELF_UPDATE", "false") }
        create("play") { dimension = "store"; buildConfigField("boolean", "SELF_UPDATE", "false") }
        // the apk on github releases: same as fdroid, plus it can update itself
        create("github") { dimension = "store"; buildConfigField("boolean", "SELF_UPDATE", "true") }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // how Offline Translator is asked
        aidl = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // IssueFormsTest reads our own form, without this a cached result hides changes to it
                it.inputs.dir(rootProject.file(".github/ISSUE_TEMPLATE"))
                    .withPropertyName("issueForms").withPathSensitivity(PathSensitivity.RELATIVE)
                // screenshots -> app/build/outputs/roborazzi. Slow, only with
                // ./gradlew :app:testFdroidDebugUnitTest -Pscreenshots
                it.systemProperty("roborazzi.test.record", "true")
                it.systemProperty("tentako.screenshots", providers.gradleProperty("screenshots").isPresent.toString())
                it.maxHeapSize = "3g"
                it.testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
    dependenciesInfo {
        // keep the Google-encrypted dependency blob out of APKs (F-Droid)
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    implementation(libs.browser)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.coil.svg)
    // animated GIFs in READMEs, Coil picks it up on its own
    implementation(libs.coil.gif)
    implementation(libs.biometric)
    implementation(libs.markdown.m3)
    implementation(libs.markdown.coil)
    implementation(libs.compose.icons.core)
    // LaTeX without a WebView
    implementation(libs.jlatexmath)
    implementation(libs.serialization.json)
    implementation(libs.work.runtime)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.work.testing)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test)
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui.test.manifest)
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
}
