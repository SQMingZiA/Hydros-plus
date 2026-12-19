package org.cqutosp.hydros

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.os.Build
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import org.cqutosp.hydros.data.notify.HydrosNotifier

private fun Context.scanIntent() = Intent(this, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    .putExtra(HydrosNotifier.EXTRA_DEEP_LINK, "scan")

private fun Context.scanAction() = PendingIntent.getActivity(this, 1500, scanIntent(),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

class ScanTile : TileService() {
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        unlockAndRun {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(scanAction())
            else startActivityAndCollapse(scanIntent())
        }
    }
}

class ScanWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val widget = RemoteViews(context.packageName, R.layout.scan_widget)
        widget.setOnClickPendingIntent(R.id.scan_widget, context.scanAction())
        ids.forEach { manager.updateAppWidget(it, widget) }
    }
}
