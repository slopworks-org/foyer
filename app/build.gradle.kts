plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "app.foyer"
    compileSdk = 37

    defaultConfig {
        applicationId = "org.slopworks.foyer"
        minSdk = 31
        targetSdk = 37
        versionCode = 11
        versionName = "1.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("github") {
            dimension = "distribution"
        }
        create("play") {
            dimension = "distribution"
        }
    }

    signingConfigs {
        // CI sets these for release builds; without them a local release build uses the debug key.
        val keystore = System.getenv("FOYER_KEYSTORE")
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("FOYER_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("FOYER_KEY_ALIAS")
                keyPassword = System.getenv("FOYER_KEY_PASSWORD") ?: System.getenv("FOYER_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        create("uiTest") {
            initWith(getByName("debug"))
            matchingFallbacks += "debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    testBuildType = "uiTest"

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        error += "MissingTranslation"
        error += "ExtraTranslation"
    }
}

androidComponents {
    onVariants(selector().withBuildType("debug")) {
        it.applicationId.set("org.slopworks.dev")
    }
    onVariants(selector().withBuildType("uiTest")) {
        it.applicationId.set("org.slopworks.test")
        it.androidTest?.applicationId?.set("org.slopworks.uitests")
    }
}

configurations.named("uiTestImplementation") {
    extendsFrom(configurations.getByName("debugImplementation"))
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(project(":search"))
    "githubImplementation"("androidx.work:work-runtime:2.11.2")

    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    // API 37 removed InputManager.getInstance; the stable runner still reflects on it.
    androidTestImplementation("androidx.test:runner:1.8.0-alpha03")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.8.0-alpha03")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
}

tasks.named("check") {
    dependsOn(
        tasks.matching {
            it.name in setOf(
                "lintPlayUiTest",
                "compileGithubUiTestAndroidTestKotlin",
                "compilePlayUiTestAndroidTestKotlin",
            )
        }
    )
}
