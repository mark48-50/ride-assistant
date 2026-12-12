import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    // -PtestBuild=benchmark runs the instrumented tests against the minified, non-debuggable build.
    testBuildType = (findProperty("testBuild") as String?) ?: "debug"
    namespace = "com.example.rideassistant"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = namespace
        minSdk = 26
        targetSdk = 36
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

    signingConfigs {
        val keystoreFile = rootProject.file("keystore.properties")
        if (keystoreFile.exists()) {
            create("release") {
                val props = Properties().apply { keystoreFile.inputStream().use { load(it) } }
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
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
            // R8 in full mode (the only mode in this AGP), with resource shrinking.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signing comes from an untracked keystore.properties, if one exists. Never from the repo.
            signingConfig = signingConfigs.findByName("release")
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".kmigb"
            isDebuggable = false
            matchingFallbacks += "release"
            // Only when instrumented tests run against this build (-PtestBuild=benchmark): the test
            // harness needs the app classes and androidx.test unrenamed. Library code is still
            // minified, which is where R8 breakage shows. The plain benchmark and release builds
            // do not use this file.
            if (findProperty("testBuild") == "benchmark") proguardFiles("proguard-test-rules.pro")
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
    constraints {
        // Media3 pulls in Guava 33.3.1, which has GHSA-xxph-c9ww-hj94 (high). 33.7.2 is the first fixed release.
        implementation(libs.guava) { because("GHSA-xxph-c9ww-hj94") }
    }
    // Compose UI. No Material library: every surface is a flat colour from RideColors, so no
    // tonal elevation tint or shadow can appear.
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lottie.compose)
    implementation(libs.lottie.views)
    debugImplementation(libs.profileinstaller)
    debugImplementation(libs.compose.test.manifest)
    add("benchmarkImplementation", libs.compose.test.manifest)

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

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(libs.android.test.ext)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.coroutines.test)
}

// Phase 5 solid-colour rule: no gradients, shader fills or shadows in the app sources.
// The Java views are still present until Phase 6 deletes them, so they are the only exception.
val verifyNoGradients by tasks.registering {
    group = "verification"
    description = "Fails when a gradient, shader fill, tonal elevation or shadow appears in app/src/main."
    val sources = fileTree("src/main") {
        include("**/*.kt", "**/*.java", "**/*.xml")
        exclude("java/com/example/rideassistant/*.java")
    }
    inputs.files(sources)
    doLast {
        val banned = Regex(
            "LinearGradient|RadialGradient|SweepGradient|ComposeShader|BitmapShader|ShaderBrush|\\bShader\\b|" +
                "Brush\\.\\w*Gradient|<gradient|tonalElevation|Modifier\\.shadow|\\.shadow\\(",
        )
        val hits = mutableListOf<String>()
        sources.forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                if (banned.containsMatchIn(line)) hits += "${file.relativeTo(projectDir)}:${index + 1}: ${line.trim()}"
            }
        }
        if (hits.isNotEmpty()) throw GradleException("Gradients or shadows found:\n" + hits.joinToString("\n"))
    }
}
tasks.named("check") { dependsOn(verifyNoGradients) }
