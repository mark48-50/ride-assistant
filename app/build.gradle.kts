plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    namespace = "com.example.rideassistant"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = namespace
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "0.8.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The golden-fixture replay exists only in these two build types, never in release.
    sourceSets {
        getByName("debug") {
            kotlin.directories.add("src/replay/java")
            assets.directories.add("$rootDir/tests/golden")
        }
        maybeCreate("benchmark").apply {
            kotlin.directories.add("src/replay/java")
            assets.directories.add("$rootDir/tests/golden")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".kmig"
            versionNameSuffix = "-kmig"
            enableUnitTestCoverage = true
        }
        release {
            isDebuggable = false
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".kmigb"
            isDebuggable = false
            matchingFallbacks += "release"
        }
    }

    buildFeatures { compose = true }

    testOptions {
        unitTests.all {
            // The golden-master fixtures live at the repository root, not in the module.
            it.systemProperty("golden.dir", rootProject.file("tests/golden").absolutePath)
            it.systemProperty("project.dir", projectDir.absolutePath)
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

room {
    // One schema folder per build type, committed so a migration can be checked against it.
    schemaDirectory("$projectDir/schemas")
}

androidComponents.finalizeDsl { extension ->
    // The profile producer creates additional release-derived targets for its tests.
    // Keep their package on the same isolated benchmark ID as our explicit build type.
    extension.buildTypes.matching { it.name in setOf("benchmarkRelease", "nonMinifiedRelease") }
        .configureEach { applicationIdSuffix = ".kmigb" }
}

dependencies {
    // The Compose compiler plugin runs on every Kotlin file in every variant and refuses to
    // compile without the runtime on the classpath, even for files that use no Compose (the
    // pure domain code). The rest of Compose stays debug-only until Phase 5.
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)

    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui)
    debugImplementation(libs.compose.material3)
    debugImplementation(libs.activity.compose)
    debugImplementation(libs.lifecycle.runtime.compose)
    debugImplementation(libs.profileinstaller)
    implementation(libs.lottie.views)

    implementation(libs.coroutines.android)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.tink)
    implementation(libs.sqlcipher)
    implementation(libs.sqlite)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)

    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(libs.android.test.ext)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.coroutines.test)
}
