plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.finall.hyperbypass"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.finall.hyperbypass"
        minSdk = 35
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.1"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    val isCi = providers.environmentVariable("CI").map(String::toBoolean).getOrElse(false)
    fun envOrNull(name: String): String? =
        providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }

    val storeFilePath = envOrNull("RELEASE_STORE_FILE")
    val storePassword = envOrNull("RELEASE_STORE_PASSWORD")
    val keyAlias = envOrNull("RELEASE_KEY_ALIAS")
    val keyPassword = envOrNull("RELEASE_KEY_PASSWORD")

    signingConfigs {
        if (storeFilePath != null && storePassword != null && keyAlias != null && keyPassword != null) {
            create("release") {
                storeFile = rootProject.file(storeFilePath)
                this.storePassword = storePassword
                this.keyAlias = keyAlias
                this.keyPassword = keyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val releaseSigning = signingConfigs.findByName("release")
            if (isCi) {
                check(releaseSigning != null) {
                    "Missing release signing environment variables in CI; refusing to build an unsigned/debug-signed release APK."
                }
            }
            signingConfig = releaseSigning ?: signingConfigs.getByName("debug")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.4")

    testImplementation("junit:junit:4.13.2")
}
