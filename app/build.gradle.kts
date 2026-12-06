plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersionCode = providers.gradleProperty("appVersionCode").orElse("1").get().toInt()
val appVersionName = providers.gradleProperty("appVersionName").orElse("1.3.30").get()

android {
    namespace = "com.lotus.gitmobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lotus.gitmobile"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "GITHUB_OWNER", "\"lotusVienna\"")
        buildConfigField("String", "GITHUB_REPO", "\"Lotus-Git-Mobile-Manager\"")
    }

    signingConfigs {
        create("release") {
            val storePath = providers.gradleProperty("releaseStoreFile").orNull
            if (!storePath.isNullOrBlank()) {
                storeFile = file(storePath)
                storePassword = providers.gradleProperty("releaseStorePassword").orNull
                keyAlias = providers.gradleProperty("releaseKeyAlias").orNull
                keyPassword = providers.gradleProperty("releaseKeyPassword").orNull
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core:plugin-api"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.kotlinx.coroutines.android)
    implementation("org.eclipse.jgit:org.eclipse.jgit:6.10.0.202406032230-r")
    debugImplementation(libs.androidx.compose.ui.tooling)
}
