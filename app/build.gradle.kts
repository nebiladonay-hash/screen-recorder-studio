plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val releaseStoreFile = providers.environmentVariable("ANDROID_RELEASE_STORE_FILE").orNull
val releaseStorePassword = providers.environmentVariable("ANDROID_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("ANDROID_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("ANDROID_RELEASE_KEY_PASSWORD").orNull
val releaseSigningReady = listOf(
    releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword
).all { !it.isNullOrBlank() }

val appVersionCode = providers.gradleProperty("VERSION_CODE").orNull?.toIntOrNull() ?: 1
val appVersionName = providers.gradleProperty("VERSION_NAME").orNull ?: "1.0.0"
val defaultPrivacyPolicyUrl = "https://screen-recorder-studio-privacy.pages.dev/"
val defaultTermsOfUseUrl = "https://screen-recorder-studio-privacy.pages.dev/terms.html"
val playIntegrityCloudProjectNumber = providers.gradleProperty("PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER").orNull ?: providers.environmentVariable("PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER").orNull ?: "0"
val securityBackendBaseUrl = providers.gradleProperty("SECURITY_BACKEND_BASE_URL").orNull ?: providers.environmentVariable("SECURITY_BACKEND_BASE_URL").orNull ?: ""
val securityBackendSpkiPins = providers.gradleProperty("SECURITY_BACKEND_SPKI_PINS").orNull ?: providers.environmentVariable("SECURITY_BACKEND_SPKI_PINS").orNull ?: ""

if (securityBackendBaseUrl.isNotBlank()) {
    require(securityBackendBaseUrl.startsWith("https://")) {
        "SECURITY_BACKEND_BASE_URL must use HTTPS."
    }
    val configuredPins = securityBackendSpkiPins.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    require(configuredPins.distinct().size >= 2 &&
        configuredPins.all { it.matches(Regex("^sha256/[A-Za-z0-9+/]{43}=$")) }) {
        "Configure at least two distinct SHA-256 SPKI pins before enabling the security backend."
    }
    require(playIntegrityCloudProjectNumber.toLongOrNull()?.let { it > 0L } == true) {
        "Configure PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER before enabling the security backend."
    }
}
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val testRewardedAdUnitId = "ca-app-pub-3940256099942544/5224354917"
val debugAdmobAppId = testAdmobAppId
val debugRewardedAdUnitId = testRewardedAdUnitId
val releaseAdmobAppId = providers.environmentVariable("ADMOB_APP_ID_RELEASE").orNull?.takeIf { it.isNotBlank() }
val releaseRewardedAdUnitId = providers.environmentVariable("ADMOB_REWARDED_AD_UNIT_ID_RELEASE").orNull?.takeIf { it.isNotBlank() }
// Hard-off until the UMP SDK and an actual consent flow are added and verified in code.
val releaseUmpConsentReady = false
val releaseAdmobEnabled = providers.environmentVariable("ADMOB_ENABLE_IN_RELEASE").orNull == "true" &&
    releaseUmpConsentReady && !releaseAdmobAppId.isNullOrBlank() && !releaseRewardedAdUnitId.isNullOrBlank()
val releaseArtifactRequested = gradle.startParameter.taskNames.any { taskName ->
    taskName.contains("bundleRelease", ignoreCase = true) ||
        taskName.contains("assembleRelease", ignoreCase = true)
}
if (releaseArtifactRequested) {
    require(releaseSigningReady) {
        "Release signing is mandatory. Set ANDROID_RELEASE_STORE_FILE, ANDROID_RELEASE_STORE_PASSWORD, ANDROID_RELEASE_KEY_ALIAS, and ANDROID_RELEASE_KEY_PASSWORD."
    }
}

require(appVersionCode > 0) { "VERSION_CODE must be a positive integer" }
require(appVersionName.isNotBlank()) { "VERSION_NAME must not be blank" }

fun quotedBuildConfig(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.screenrecorderstudio.app"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.screenrecorderstudio.app"
        minSdk = 29
        targetSdk = 36
        ndk {
            abiFilters += setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "PLAY_INTEGRITY_CLOUD_PROJECT_NUMBER", quotedBuildConfig(playIntegrityCloudProjectNumber))
        buildConfigField("String", "SECURITY_BACKEND_BASE_URL", quotedBuildConfig(securityBackendBaseUrl))
        buildConfigField("String", "SECURITY_BACKEND_SPKI_PINS", quotedBuildConfig(securityBackendSpkiPins))
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["admobAppId"] = testAdmobAppId
        buildConfigField("String", "ADMOB_REWARDED_AD_UNIT_ID", quotedBuildConfig(testRewardedAdUnitId))
        buildConfigField("boolean", "ADMOB_ENABLED", "false")
    }

    signingConfigs {
        create("release") {
            if (releaseSigningReady) {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            if (releaseSigningReady) signingConfig = signingConfigs.getByName("release")
            manifestPlaceholders["admobAppId"] = debugAdmobAppId
            buildConfigField("String", "ADMOB_REWARDED_AD_UNIT_ID", quotedBuildConfig(debugRewardedAdUnitId))
            buildConfigField("boolean", "ADMOB_ENABLED", "true")
            buildConfigField("String", "ENVIRONMENT", "\"debug\"")
            buildConfigField("String", "PRIVACY_POLICY_URL", quotedBuildConfig(providers.environmentVariable("PRIVACY_POLICY_URL_DEBUG").orNull?.takeIf { it.isNotBlank() } ?: defaultPrivacyPolicyUrl))
            buildConfigField("String", "TERMS_OF_USE_URL", quotedBuildConfig(providers.environmentVariable("TERMS_OF_USE_URL_DEBUG").orNull?.takeIf { it.isNotBlank() } ?: defaultTermsOfUseUrl))
            buildConfigField("String", "SENTRY_DSN", quotedBuildConfig(providers.environmentVariable("SENTRY_DSN_DEBUG").orNull ?: ""))
            buildConfigField("String", "STRIPE_PUBLISHABLE_KEY", quotedBuildConfig(providers.environmentVariable("STRIPE_PUBLISHABLE_KEY_DEBUG").orNull ?: ""))
        }

        create("staging") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            isDebuggable = true
            manifestPlaceholders["admobAppId"] = debugAdmobAppId
            buildConfigField("String", "ADMOB_REWARDED_AD_UNIT_ID", quotedBuildConfig(debugRewardedAdUnitId))
            buildConfigField("boolean", "ADMOB_ENABLED", "true")
            signingConfig = if (releaseSigningReady) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            buildConfigField("String", "ENVIRONMENT", "\"staging\"")
            buildConfigField("String", "PRIVACY_POLICY_URL", quotedBuildConfig(providers.environmentVariable("PRIVACY_POLICY_URL_STAGING").orNull?.takeIf { it.isNotBlank() } ?: defaultPrivacyPolicyUrl))
            buildConfigField("String", "TERMS_OF_USE_URL", quotedBuildConfig(providers.environmentVariable("TERMS_OF_USE_URL_STAGING").orNull?.takeIf { it.isNotBlank() } ?: defaultTermsOfUseUrl))
            buildConfigField("String", "SENTRY_DSN", quotedBuildConfig(providers.environmentVariable("SENTRY_DSN_STAGING").orNull ?: ""))
            buildConfigField("String", "STRIPE_PUBLISHABLE_KEY", quotedBuildConfig(providers.environmentVariable("STRIPE_PUBLISHABLE_KEY_STAGING").orNull ?: ""))
        }

        release {
            // Ask AGP to retain full native debug symbols for Play Console crash/ANR symbolication.
            ndk {
                debugSymbolLevel = "FULL"
            }
            manifestPlaceholders["admobAppId"] = releaseAdmobAppId ?: testAdmobAppId
            buildConfigField("String", "ADMOB_REWARDED_AD_UNIT_ID", quotedBuildConfig(releaseRewardedAdUnitId ?: testRewardedAdUnitId))
            // Release ads stay off until real IDs and the User Messaging Platform consent flow are integrated.
            buildConfigField("boolean", "ADMOB_ENABLED", releaseAdmobEnabled.toString())
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (releaseSigningReady) signingConfigs.getByName("release") else null
            buildConfigField("String", "ENVIRONMENT", "\"production\"")
            buildConfigField("String", "PRIVACY_POLICY_URL", quotedBuildConfig(providers.environmentVariable("PRIVACY_POLICY_URL_RELEASE").orNull?.takeIf { it.isNotBlank() } ?: defaultPrivacyPolicyUrl))
            buildConfigField("String", "TERMS_OF_USE_URL", quotedBuildConfig(providers.environmentVariable("TERMS_OF_USE_URL_RELEASE").orNull?.takeIf { it.isNotBlank() } ?: defaultTermsOfUseUrl))
            buildConfigField("String", "SENTRY_DSN", quotedBuildConfig(providers.environmentVariable("SENTRY_DSN_RELEASE").orNull ?: ""))
            buildConfigField("String", "STRIPE_PUBLISHABLE_KEY", quotedBuildConfig(providers.environmentVariable("STRIPE_PUBLISHABLE_KEY_RELEASE").orNull ?: ""))
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // ui-graphics exposes PathIterator through this bridge, but the app does not use it.
    // Keep the AndroidX classes while excluding the unused JNI library from packaged variants.
    packaging {
        jniLibs {
            excludes += "**/libandroidx.graphics.path.so"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget("17"))
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.sentry.android)
    implementation(libs.google.play.services.ads)
    implementation(libs.play.integrity)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.okhttp)
    implementation(libs.gifencoder)
    implementation(libs.rootencoder.library)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
