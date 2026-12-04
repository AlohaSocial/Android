// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

import com.android.build.api.dsl.TestExtension
import social.aloha.buildlogic.configureFlavors

plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

extensions.configure<TestExtension> {
    namespace = "social.aloha.benchmark"
    val (api, minor) = libs.versions.compileSdk.get().split('.').map(String::toInt)
    compileSdk { version = release(api) { minorApiLevel = minor } }
    defaultConfig {
        minSdk = 28
        targetSdk = libs.versions.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    configureFlavors(this)
    targetProjectPath = ":app"
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
