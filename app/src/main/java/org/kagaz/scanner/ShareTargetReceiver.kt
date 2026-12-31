package org.kagaz.scanner

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build

/** Hears from Android which app was picked in the share sheet for a PDF or Word file. Nothing is sent anywhere. */
class ShareTargetReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        @Suppress("DEPRECATION")
        val target = intent.getParcelableExtra<ComponentName>(Intent.EXTRA_CHOSEN_COMPONENT)
        Growth.onShareTarget(ctx, target?.packageName)
    }

    companion object {
        fun sender(ctx: Context): IntentSender {
            // Mutable so that Android can add the chosen app; safe because the intent names our own receiver.
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            return PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ShareTargetReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or mutable).intentSender
        }
    }
}
