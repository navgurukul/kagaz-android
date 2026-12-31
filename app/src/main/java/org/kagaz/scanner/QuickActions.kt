package org.kagaz.scanner

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews

/** Entry points that open Kagaz straight into a scanner: widget, quick-settings tiles,
 *  and launcher shortcuts (res/xml/shortcuts.xml). */
object QuickActions {
    const val SCAN_DOC = "org.kagaz.scanner.SCAN_DOC"
    const val SCAN_QR = "org.kagaz.scanner.SCAN_QR"

    fun intent(context: Context, action: String) = Intent(context, MainActivity::class.java)
        .setAction(action)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun pending(context: Context, action: String): PendingIntent = PendingIntent.getActivity(
        context, action.hashCode(), intent(context, action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class ScanWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_scan).apply {
            setOnClickPendingIntent(R.id.widget_scan_doc, QuickActions.pending(context, QuickActions.SCAN_DOC))
            setOnClickPendingIntent(R.id.widget_scan_qr, QuickActions.pending(context, QuickActions.SCAN_QR))
        }
        manager.updateAppWidget(ids, views)
    }
}

abstract class ScanTile(private val action: String) : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }
    }

    override fun onClick() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(QuickActions.pending(this, action))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(QuickActions.intent(this, action))
        }
    }
}

class DocScanTile : ScanTile(QuickActions.SCAN_DOC)
class QrScanTile : ScanTile(QuickActions.SCAN_QR)
