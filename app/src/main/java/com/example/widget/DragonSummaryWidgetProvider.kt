package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.util.BengaliFormat

class DragonSummaryWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        private const val PREFS_NAME = "dragon_widget_prefs"
        private const val KEY_SHOP_NAME = "shop_name"
        private const val KEY_TODAY_SALES = "today_sales"
        private const val KEY_TODAY_COLLECTION = "today_collection"
        private const val KEY_TOTAL_DUE = "total_due"
        private const val KEY_UPDATED_AT = "updated_at"

        fun saveSnapshotAndRefresh(
            context: Context,
            shopName: String,
            todaySales: Double,
            todayCollection: Double,
            totalDue: Double
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_SHOP_NAME, shopName.ifBlank { "CashFlow" })
                .putString(KEY_TODAY_SALES, BengaliFormat.formatTaka(todaySales))
                .putString(KEY_TODAY_COLLECTION, BengaliFormat.formatTaka(todayCollection))
                .putString(KEY_TOTAL_DUE, BengaliFormat.formatTaka(totalDue))
                .putString(KEY_UPDATED_AT, BengaliFormat.formatTime(System.currentTimeMillis()))
                .apply()

            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, DragonSummaryWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            for (id in ids) {
                updateWidget(context, manager, id)
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val views = RemoteViews(context.packageName, R.layout.widget_dragon_summary).apply {
                setTextViewText(R.id.widget_shop_name, prefs.getString(KEY_SHOP_NAME, "CashFlow"))
                setTextViewText(R.id.widget_today_sales, prefs.getString(KEY_TODAY_SALES, "৳ ০"))
                setTextViewText(R.id.widget_today_collection, prefs.getString(KEY_TODAY_COLLECTION, "৳ ০"))
                setTextViewText(R.id.widget_total_due, prefs.getString(KEY_TOTAL_DUE, "৳ ০"))
                setTextViewText(R.id.widget_updated_at, prefs.getString(KEY_UPDATED_AT, "লাইভ"))

                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    0,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
