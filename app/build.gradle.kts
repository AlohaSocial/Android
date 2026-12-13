// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

plugins {
    alias(libs.plugins.aloha.android.application)
    alias(libs.plugins.aloha.android.compose)
    alias(libs.plugins.aloha.android.hilt)
    alias(libs.plugins.aloha.screenshot)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.baselineprofile)
    // every dependency and its licence, gathered at build time for Settings, About
    alias(libs.plugins.aboutlibraries)
}

// CI's QA build: a debug build under its own application ID, name and sign-in callback, so it installs
// alongside any other Aloha build
val qa = providers.gradleProperty("aloha.qa").orNull == "true"

android {
    namespace = "social.aloha.android"
    defaultConfig {
        applicationId = "social.aloha.android"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["oauthScheme"] = "alohasocial"
        buildConfigField("String", "OAUTH_SCHEME", "\"alohasocial\"")
    }
    if (qa) {
        buildTypes.getByName("debug") {
            applicationIdSuffix = ".qa"
            manifestPlaceholders["oauthScheme"] = "alohasocial-qa"
            buildConfigField("String", "OAUTH_SCHEME", "\"alohasocial-qa\"")
        }
        sourceSets.getByName("debug").res.directories.add("src/qa/res")
    }
    buildFeatures {
        buildConfig = true
    }
    packaging {
        jniLibs.excludes += "lib/x86/libmlkit_google_ocr_pipeline.so"
    }
}

baselineProfile {
    // generated on a device by :benchmark, checked in under src/main/generated/baselineProfiles: both
    // flavours run the same code, so one profile serves every variant
    automaticGenerationDuringBuild = false
    mergeIntoMain = true
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":core:navigation"))
    implementation(project(":core:platform"))
    implementation(project(":core:data"))
    implementation(project(":core:datastore"))
    implementation(project(":core:network"))
    implementation(project(":core:media"))
    implementation(project(":feature:composer"))
    implementation(project(":core:sync"))
    implementation(libs.androidx.hilt.work)
    implementation(project(":feature:signin"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:thread"))
    implementation(project(":feature:timeline"))
    implementation(project(":feature:photos"))
    implementation(project(":feature:stories"))
    implementation(project(":feature:video"))
    implementation(project(":feature:shorts"))
    implementation(project(":feature:audio"))
    implementation(project(":feature:search"))
    implementation(project(":feature:explore"))
    implementation(project(":feature:lists"))
    implementation(project(":feature:hashtags"))
    implementation(project(":feature:saved"))
    implementation(project(":feature:conversations"))
    implementation(project(":feature:safety"))
    implementation(project(":feature:moderation"))
    implementation(project(":feature:mediaviewer"))
    implementation(project(":feature:notifications"))
    implementation(project(":widget"))
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.compose.material3.adaptive.navigation3)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.serialization.json)
    implementation(project(":core:intelligence"))
    // Gemini Nano, Google's part of the on-device features, in the Play build alone
    "gplayImplementation"(libs.mlkit.genai.prompt)
    "gplayImplementation"(libs.mlkit.text.recognition)
    // the watch app asking for the account in use, over Wear's Data Layer
    "gplayImplementation"(libs.play.services.wearable)
    "gplayImplementation"(libs.kotlinx.coroutines.play.services)
    testImplementation(project(":core:testing"))
    testImplementation(libs.aboutlibraries.core)
    testImplementation(project(":core:database"))
    baselineProfile(project(":benchmark"))
}
