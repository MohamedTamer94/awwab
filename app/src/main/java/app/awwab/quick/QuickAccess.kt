package app.awwab.quick

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import app.awwab.MainActivity
import app.awwab.R

/**
 * Ways to reach the urge routine without opening the app and looking for a button.
 * Every label is discreet ("أوّاب" / "لحظة") so nothing tells an onlooker what it is for.
 */
object QuickAccess {
    fun urgeIntent(context: Context): Intent = MainActivity.intent(context, MainActivity.ROUTE_URGE)

    fun urgePendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 7, urgeIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Long-press shortcut on the launcher icon. Dynamic so it works for the debug package too. */
    fun publishShortcut(context: Context) {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        val shortcut = ShortcutInfo.Builder(context, "moment")
            .setShortLabel(context.getString(R.string.quick_label))
            .setLongLabel(context.getString(R.string.quick_label_long))
            .setIcon(Icon.createWithResource(context, R.drawable.ic_moment))
            .setIntent(urgeIntent(context).setAction(Intent.ACTION_VIEW))
            .build()
        runCatching { sm.dynamicShortcuts = listOf(shortcut) }
    }
}

/** Quick Settings tile: pull down the shade, tap, and the routine opens. */
class MomentTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            label = getString(R.string.app_name)
            if (Build.VERSION.SDK_INT >= 29) subtitle = getString(R.string.quick_label)
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(QuickAccess.urgePendingIntent(this))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(QuickAccess.urgeIntent(this))
        }
    }
}

/** A small, calm home-screen widget. */
class MomentWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_moment).apply {
            setOnClickPendingIntent(R.id.widget_root, QuickAccess.urgePendingIntent(context))
        }
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}
