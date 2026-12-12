plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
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
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".kmig"
            versionNameSuffix = "-kmig"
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
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

androidComponents.finalizeDsl { extension ->
    // The profile producer creates additional release-derived targets for its tests.
    // Keep their package on the same isolated benchmark ID as our explicit build type.
    extension.buildTypes.matching { it.name in setOf("benchmarkRelease", "nonMinifiedRelease") }
        .configureEach { applicationIdSuffix = ".kmigb" }
}

dependencies {
    debugImplementation(platform(libs.compose.bom))
    debugImplementation(libs.compose.ui)
    debugImplementation(libs.compose.material3)
    debugImplementation(libs.activity.compose)
    debugImplementation(libs.lifecycle.runtime.compose)
    debugImplementation(libs.profileinstaller)
    implementation(libs.lottie.views)
}
