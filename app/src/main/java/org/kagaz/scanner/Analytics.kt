package org.kagaz.scanner

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Anonymous usage analytics (Google Analytics for Firebase).
 *
 * Privacy rules for this file:
 *  - Never log document content, recognised text, QR values, titles, or anything a user typed.
 *  - Only counts and coarse categories (e.g. "pages=3", "kind=Wi-Fi", "script=hindi").
 *  - Advertising ID, Android ID and ad personalisation are disabled in the manifest.
 *  - Users can switch collection off in Settings.
 *
 * If google-services.json is absent (local dev), Firebase is not configured and every
 * call here is a no-op.
 */
object Analytics {
    private var fa: FirebaseAnalytics? = null

    fun init(context: Context, enabled: Boolean) {
        fa = runCatching { FirebaseAnalytics.getInstance(context.applicationContext) }.getOrNull()
        setEnabled(enabled)
    }

    fun setEnabled(on: Boolean) {
        fa?.setAnalyticsCollectionEnabled(on)
    }

    fun screen(name: String) = event(FirebaseAnalytics.Event.SCREEN_VIEW, FirebaseAnalytics.Param.SCREEN_NAME to name)

    fun event(name: String, vararg params: Pair<String, Any>) {
        val f = fa ?: return
        val b = Bundle()
        params.forEach { (k, v) ->
            when (v) {
                is Int -> b.putLong(k, v.toLong())
                is Long -> b.putLong(k, v)
                is Boolean -> b.putString(k, v.toString())
                else -> b.putString(k, v.toString().take(100))
            }
        }
        runCatching { f.logEvent(name, b) }
    }
}
