package io.github.impostor343.luma.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import io.github.impostor343.luma.R

/**
 * Centralized widget coordinator guaranteeing that all 4 widgets always mirror Luma's data & preferences.
 */
object LumaWidgetUpdater {

    fun refreshAll(context: Context) {
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)

        val mascotIds = mgr.getAppWidgetIds(ComponentName(appCtx, MascotWidgetProvider::class.java))
        if (mascotIds.isNotEmpty()) {
            MascotWidgetProvider.updateWidgets(appCtx, mgr, mascotIds)
        }

        val calIds = mgr.getAppWidgetIds(ComponentName(appCtx, MonthlyCalendarWidgetProvider::class.java))
        if (calIds.isNotEmpty()) {
            MonthlyCalendarWidgetProvider.updateWidgets(appCtx, mgr, calIds)
        }

        val agendaIds = mgr.getAppWidgetIds(ComponentName(appCtx, AgendaWidgetProvider::class.java))
        if (agendaIds.isNotEmpty()) {
            AgendaWidgetProvider.updateWidgets(appCtx, mgr, agendaIds)
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(agendaIds, R.id.agenda_list_view)
        }

        val quoteIds = mgr.getAppWidgetIds(ComponentName(appCtx, QuoteWidgetProvider::class.java))
        if (quoteIds.isNotEmpty()) {
            QuoteWidgetProvider.updateWidgets(appCtx, mgr, quoteIds)
        }

        val nextClassIds = mgr.getAppWidgetIds(ComponentName(appCtx, NextClassExamWidgetProvider::class.java))
        if (nextClassIds.isNotEmpty()) {
            NextClassExamWidgetProvider.updateWidgets(appCtx, mgr, nextClassIds)
        }

        val subjectsGridIds = mgr.getAppWidgetIds(ComponentName(appCtx, SubjectsGridWidgetProvider::class.java))
        if (subjectsGridIds.isNotEmpty()) {
            SubjectsGridWidgetProvider.updateWidgets(appCtx, mgr, subjectsGridIds)
        }
    }
}
