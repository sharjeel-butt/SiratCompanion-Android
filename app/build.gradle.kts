
plugins {
    // AGP 9 has Kotlin support built in, so the standalone
    // `org.jetbrains.kotlin.android` plugin is neither needed nor permitted
    // (it would register a duplicate `kotlin` extension). The Compose compiler
    // still needs its own plugin, which does not touch that extension.
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.siratcompanion.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.siratcompanion.android"
        minSdk = 24
        targetSdk = 36
        versionCode = 4000016
        versionName = "4.1.6"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables.useSupportLibrary = true
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // `dbz` payloads are gzip streams: storing them uncompressed avoids a
        // pointless deflate pass, which cannot shrink already-compressed data.
        // Fonts and OGG samples are equally incompressible in practice.
        //
        // NOTE: never use a `.gz` extension for a bundled asset. AGP's resource
        // merger transparently decompresses `.gz` assets at packaging time,
        // which inflated the debug APK from 95 MB of assets to 356 MB.
        noCompress += listOf("dbz", "ttf", "otf", "ogg")
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/DEPENDENCIES",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*"
            )
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.addAll("-Xjvm-default=all")
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    // `material-icons-extended` is deliberately NOT a dependency. The app's 75
    // icons are converted from its own SVGs into VectorDrawables (see
    // tools/convert_resources.py); pulling in the extended icon set would add
    // tens of thousands of unused vectors to the dex.
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.intents)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}



