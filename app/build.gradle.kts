plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.apom.music"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.apom.music"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "1.1.0"
    }

    buildFeatures {
        compose = true
    }

    signingConfigs {
        val ksPath = System.getenv("APOM_KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("APOM_KEYSTORE_PASSWORD").orEmpty()
                keyAlias = System.getenv("APOM_KEY_ALIAS").orEmpty()
                keyPassword = System.getenv("APOM_KEY_PASSWORD").orEmpty()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            val releaseSigning = signingConfigs.findByName("release")
            if (releaseSigning == null && System.getenv("CI") == "true") {
                error("Missing release signing config in CI! Set APOM_KEYSTORE_PATH, APOM_KEYSTORE_PASSWORD, APOM_KEY_ALIAS, and APOM_KEY_PASSWORD.")
            }
            signingConfig = releaseSigning ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:local"))
    implementation(project(":core:innertube"))
    implementation(project(":core:lyrics"))
    implementation(project(":core:audio"))
    implementation(project(":core:downloader"))
    implementation(project(":core:player"))

    implementation(project(":feature:onboarding"))
    implementation(project(":feature:feed"))
    implementation(project(":feature:local"))
    implementation(project(":feature:search"))
    implementation(project(":feature:player"))
    implementation(project(":feature:audiotune"))
    implementation(project(":feature:stats"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
