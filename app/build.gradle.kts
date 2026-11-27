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
val defaultPrivacyPolicyUrl = "https://github.com/nebiladonay-hash/screen-recorder-studio/blob/implementation/docs/PRIVACY_POLICY.md"
val defaultTermsOfUseUrl = "https://github.com/nebiladonay-hash/screen-recorder-studio/blob/implementation/docs/TERMS_OF_USE.md"
require(appVersionCode > 0) { "VERSION_CODE must be a positive integer" }
require(appVersionName.isNotBlank()) { "VERSION_NAME must not be blank" }

fun quotedBuildConfig(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.screenrecorderstudio.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.screenrecorderstudio.app"
        minSdk = 29
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
            buildConfigField("String", "ENVIRONMENT", "\"debug\"")
            buildConfigField("String", "PRIVACY_POLICY_URL", quotedBuildConfig(providers.environmentVariable("PRIVACY_POLICY_URL_DEBUG").orNull?.takeIf { it.isNotBlank() } ?: defaultPrivacyPolicyUrl))
            buildConfigField("String", "TERMS_OF_USE_URL", quotedBuildConfig(providers.environmentVariable("TERMS_OF_USE_URL_DEBUG").orNull?.takeIf { it.isNotBlank() } ?: defaultTermsOfUseUrl))
            buildConfigField("String", "SENTRY_DSN", quotedBuildConfig(providers.environmentVariable("SENTRY_DSN_DEBUG").orNull ?: ""))
            buildConfigField("String", "ADMOB_APP_ID", quotedBuildConfig(providers.environmentVariable("ADMOB_APP_ID_DEBUG").orNull ?: ""))
            buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", quotedBuildConfig(providers.environmentVariable("ADMOB_REWARDED_UNIT_ID_DEBUG").orNull ?: ""))
            buildConfigField("String", "STRIPE_PUBLISHABLE_KEY", quotedBuildConfig(providers.environmentVariable("STRIPE_PUBLISHABLE_KEY_DEBUG").orNull ?: ""))
        }

        create("staging") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("String", "ENVIRONMENT", "\"staging\"")
            buildConfigField("String", "PRIVACY_POLICY_URL", quotedBuildConfig(providers.environmentVariable("PRIVACY_POLICY_URL_STAGING").orNull?.takeIf { it.isNotBlank() } ?: defaultPrivacyPolicyUrl))
            buildConfigField("String", "TERMS_OF_USE_URL", quotedBuildConfig(providers.environmentVariable("TERMS_OF_USE_URL_STAGING").orNull?.takeIf { it.isNotBlank() } ?: defaultTermsOfUseUrl))
            buildConfigField("String", "SENTRY_DSN", quotedBuildConfig(providers.environmentVariable("SENTRY_DSN_STAGING").orNull ?: ""))
            buildConfigField("String", "ADMOB_APP_ID", quotedBuildConfig(providers.environmentVariable("ADMOB_APP_ID_STAGING").orNull ?: ""))
            buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", quotedBuildConfig(providers.environmentVariable("ADMOB_REWARDED_UNIT_ID_STAGING").orNull ?: ""))
            buildConfigField("String", "STRIPE_PUBLISHABLE_KEY", quotedBuildConfig(providers.environmentVariable("STRIPE_PUBLISHABLE_KEY_STAGING").orNull ?: ""))
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (releaseSigningReady) signingConfigs.getByName("release") else null
            buildConfigField("String", "ENVIRONMENT", "\"production\"")
            buildConfigField("String", "PRIVACY_POLICY_URL", quotedBuildConfig(providers.environmentVariable("PRIVACY_POLICY_URL_RELEASE").orNull?.takeIf { it.isNotBlank() } ?: defaultPrivacyPolicyUrl))
            buildConfigField("String", "TERMS_OF_USE_URL", quotedBuildConfig(providers.environmentVariable("TERMS_OF_USE_URL_RELEASE").orNull?.takeIf { it.isNotBlank() } ?: defaultTermsOfUseUrl))
            buildConfigField("String", "SENTRY_DSN", quotedBuildConfig(providers.environmentVariable("SENTRY_DSN_RELEASE").orNull ?: ""))
            buildConfigField("String", "ADMOB_APP_ID", quotedBuildConfig(providers.environmentVariable("ADMOB_APP_ID_RELEASE").orNull ?: ""))
            buildConfigField("String", "ADMOB_REWARDED_UNIT_ID", quotedBuildConfig(providers.environmentVariable("ADMOB_REWARDED_UNIT_ID_RELEASE").orNull ?: ""))
            buildConfigField("String", "STRIPE_PUBLISHABLE_KEY", quotedBuildConfig(providers.environmentVariable("STRIPE_PUBLISHABLE_KEY_RELEASE").orNull ?: ""))
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.sentry.android)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
