package com.screenrecorderstudio.app.diagnostics

import android.content.Context
import com.screenrecorderstudio.app.BuildConfig
import io.sentry.Sentry
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid

/** Consent-gated crash and ANR reporting. Disabled by default and without a build DSN. */
object DiagnosticsReporter {
    private const val PREFERENCES = "privacy"
    private const val KEY_DIAGNOSTICS_CONSENT = "diagnostics_consent"

    fun isAvailable(): Boolean = BuildConfig.SENTRY_DSN.isNotBlank()

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getBoolean(KEY_DIAGNOSTICS_CONSENT, false)

    fun initializeIfConsented(context: Context) {
        if (isEnabled(context)) initialize(context)
    }

    fun setConsent(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DIAGNOSTICS_CONSENT, enabled)
            .apply()
        if (enabled) initialize(context) else Sentry.close()
    }

    private fun initialize(context: Context) {
        val dsn = BuildConfig.SENTRY_DSN
        if (dsn.isBlank()) return
        SentryAndroid.init(context.applicationContext) { options ->
            options.dsn = dsn
            options.environment = BuildConfig.ENVIRONMENT
            options.release = "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
            options.isSendDefaultPii = false
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            options.isAnrEnabled = true
            options.isEnableUserInteractionTracing = false
            options.tracesSampleRate = 0.0
            options.beforeSend = SentryOptions.BeforeSendCallback { event, _ ->
                event.user = null
                event.request = null
                event.message = null
                event.throwable = null
                event.breadcrumbs?.clear()
                event.tags = emptyMap()
                event.extras = emptyMap()
                event.contexts.clear()
                event.exceptions?.forEach { exception ->
                    exception.value = "redacted"
                }
                event
            }
        }
    }
}
