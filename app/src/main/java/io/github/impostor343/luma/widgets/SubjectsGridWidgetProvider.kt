package io.github.impostor343.luma.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import io.github.impostor343.luma.MainActivity
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.domain.AttendanceCalculator
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.domain.SubjectInitials
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Widget F (4×4): Subjects Quick-Access Icon Grid Widget.
 * - Supports up to 10 rounded subject initial icons (colored per subject, showing initials + live attendance %).
 * - Tapping any subject icon deep-links directly into that Subject's detail screen
 *   (Attendance & uploaded PDFs/Notes/Question Bank ONLY — not planners or anything else).
 */
class SubjectsGridWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        updateWidgets(context, appWidgetManager, appWidgetIds) {
            pendingResult.finish()
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = goAsync()
        updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId)) {
            pendingResult.finish()
        }
    }

    companion object {
        const val MAX_ICONS = 10

        private data class SlotIds(
            val containerId: Int,
            val iconId: Int,
            val metaId: Int
        )

        private val SLOTS = listOf(
            SlotIds(R.id.subgrid_slot_0, R.id.subgrid_icon_0, R.id.subgrid_meta_0),
            SlotIds(R.id.subgrid_slot_1, R.id.subgrid_icon_1, R.id.subgrid_meta_1),
            SlotIds(R.id.subgrid_slot_2, R.id.subgrid_icon_2, R.id.subgrid_meta_2),
            SlotIds(R.id.subgrid_slot_3, R.id.subgrid_icon_3, R.id.subgrid_meta_3),
            SlotIds(R.id.subgrid_slot_4, R.id.subgrid_icon_4, R.id.subgrid_meta_4),
            SlotIds(R.id.subgrid_slot_5, R.id.subgrid_icon_5, R.id.subgrid_meta_5),
            SlotIds(R.id.subgrid_slot_6, R.id.subgrid_icon_6, R.id.subgrid_meta_6),
            SlotIds(R.id.subgrid_slot_7, R.id.subgrid_icon_7, R.id.subgrid_meta_7),
            SlotIds(R.id.subgrid_slot_8, R.id.subgrid_icon_8, R.id.subgrid_meta_8),
            SlotIds(R.id.subgrid_slot_9, R.id.subgrid_icon_9, R.id.subgrid_meta_9)
        )

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            onComplete: () -> Unit = {}
        ) {
            val appCtx = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = LumaDatabase.getInstance(appCtx)
                    val todayIso = LocalDate.now(LumaTime.zone()).toString()
                    val activeSem = db.collegeDao().getActiveSemester()
                    // Strictly query ONLY the currently active semester's subjects, attendance, and chapters
                    val allSubjects = if (activeSem != null) db.collegeDao().getSubjectsForSemester(activeSem.id) else emptyList()
                    val activeSubjectIds = allSubjects.map { it.id }.toSet()
                    val attendance = if (activeSem != null) db.collegeDao().getAttendanceForSemester(activeSem.id) else emptyList()
                    val chapterCountBySubject = if (activeSubjectIds.isNotEmpty()) {
                        db.studyVaultDao().getAllChaptersSnapshot()
                            .filter { it.subjectId in activeSubjectIds }
                            .groupingBy { it.subjectId }
                            .eachCount()
                    } else emptyMap()
                    val threshold = activeSem?.attendanceThresholdPercent ?: 70

                    val subjects = allSubjects.take(MAX_ICONS)
                    val attendanceBySubject = attendance.groupBy { it.subjectId }
                    val overallSummary = AttendanceCalculator.calculateOverall(allSubjects, attendance, threshold, todayIso)

                    val openCollegePi = PendingIntent.getActivity(
                        appCtx, 4799,
                        Intent(appCtx, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            putExtra(MainActivity.EXTRA_OPEN_TAB, "college")
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val iconSizePx = (56f * appCtx.resources.displayMetrics.density).toInt().coerceIn(96, 220)

                    for (widgetId in appWidgetIds) {
                        val rv = RemoteViews(appCtx.packageName, R.layout.widget_subjects_grid)
                        rv.setOnClickPendingIntent(R.id.subgrid_widget_root, openCollegePi)
                        rv.setTextViewText(R.id.subgrid_semester_title, activeSem?.name ?: "Luma Subjects")
                        rv.setTextViewText(
                            R.id.subgrid_overall_badge,
                            AttendanceCalculator.smartBunkBadge(overallSummary)
                        )
                        rv.setTextColor(
                            R.id.subgrid_overall_badge,
                            when {
                                overallSummary.totalConducted == 0 -> Color.parseColor("#0F3566")
                                overallSummary.isBelowThreshold -> Color.parseColor("#C6383F")
                                overallSummary.isNearThreshold -> Color.parseColor("#B86B11")
                                else -> Color.parseColor("#1A7F55")
                            }
                        )

                        if (subjects.isEmpty()) {
                            rv.setViewVisibility(R.id.subgrid_empty_view, View.VISIBLE)
                            rv.setViewVisibility(R.id.subgrid_rows_container, View.GONE)
                            SLOTS.forEach { slot ->
                                rv.setViewVisibility(slot.containerId, View.GONE)
                                rv.setImageViewBitmap(slot.iconId, null)
                                rv.setTextViewText(slot.metaId, "")
                            }
                        } else {
                            rv.setViewVisibility(R.id.subgrid_empty_view, View.GONE)
                            rv.setViewVisibility(R.id.subgrid_rows_container, View.VISIBLE)
                            rv.setViewVisibility(R.id.subgrid_row_1, View.VISIBLE)
                            rv.setViewVisibility(R.id.subgrid_row_2, if (subjects.size > 4) View.VISIBLE else View.GONE)
                            rv.setViewVisibility(R.id.subgrid_row_3, if (subjects.size > 8) View.VISIBLE else View.GONE)

                            SLOTS.forEachIndexed { idx, slot ->
                                val sub = subjects.getOrNull(idx)
                                if (sub == null) {
                                    rv.setViewVisibility(slot.containerId, View.GONE)
                                    rv.setImageViewBitmap(slot.iconId, null)
                                    rv.setTextViewText(slot.metaId, "")
                                } else {
                                    rv.setViewVisibility(slot.containerId, View.VISIBLE)
                                    val initials = SubjectInitials.resolve(sub)
                                    val iconOpt = io.github.impostor343.luma.domain.SubjectVisuals.optionForKey(sub.iconKey)
                                    val badgeLabel = iconOpt.widgetGlyph.ifBlank { initials }
                                    val bgColor = runCatching { Color.parseColor(sub.colorHex) }
                                        .getOrDefault(Color.parseColor("#2563EB"))
                                    val fgColor = io.github.impostor343.luma.domain.SubjectVisuals.resolveIconArgb(sub.iconColorHex, bgColor)
                                    val bmp = renderRoundedInitialIcon(
                                        label = badgeLabel,
                                        subInitials = if (iconOpt.widgetGlyph.isNotBlank()) initials else null,
                                        bgColor = bgColor,
                                        fgColor = fgColor,
                                        sizePx = iconSizePx
                                    )
                                    rv.setImageViewBitmap(slot.iconId, bmp)

                                    val subSummary = AttendanceCalculator.calculateForSubject(
                                        subject = sub,
                                        subjectRecords = attendanceBySubject[sub.id].orEmpty(),
                                        thresholdPercent = threshold,
                                        todayIso = todayIso
                                    )
                                    val chCount = chapterCountBySubject[sub.id] ?: 0
                                    val metaStr = when {
                                        subSummary.totalConducted > 0 && chCount > 0 ->
                                            String.format(Locale.US, "%.0f%%·%dch", subSummary.percentage, chCount)
                                        subSummary.totalConducted > 0 ->
                                            String.format(Locale.US, "%.0f%%", subSummary.percentage)
                                        chCount > 0 -> "$chCount ch"
                                        else -> initials
                                    }
                                    rv.setTextViewText(slot.metaId, metaStr)
                                    rv.setTextColor(
                                        slot.metaId,
                                        when {
                                            subSummary.totalConducted == 0 -> Color.parseColor("#475569")
                                            subSummary.isBelowThreshold -> Color.parseColor("#C6383F")
                                            subSummary.isNearThreshold -> Color.parseColor("#B86B11")
                                            else -> Color.parseColor("#1A7F55")
                                        }
                                    )

                                    // Direct deep link into this Subject's detail view (Attendance + PDFs ONLY)
                                    val openSubjectIntent = Intent(appCtx, MainActivity::class.java).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                        putExtra(MainActivity.EXTRA_OPEN_TAB, "college")
                                        putExtra(MainActivity.EXTRA_OPEN_SUBJECT_ID, sub.id)
                                    }
                                    val subPi = PendingIntent.getActivity(
                                        appCtx,
                                        4700 + idx,
                                        openSubjectIntent,
                                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                    rv.setOnClickPendingIntent(slot.containerId, subPi)
                                }
                            }
                        }

                        appWidgetManager.updateAppWidget(widgetId, rv)
                    }
                } finally {
                    onComplete()
                }
            }
        }

        /** Renders a crisp anti-aliased rounded squircle icon with custom background, icon/glyph or bold initials, and contrast color. */
        private fun renderRoundedInitialIcon(
            label: String,
            subInitials: String?,
            bgColor: Int,
            fgColor: Int,
            sizePx: Int
        ): Bitmap {
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val pad = sizePx * 0.04f
            val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = bgColor
                style = Paint.Style.FILL
            }
            val radius = sizePx * 0.34f
            canvas.drawRoundRect(rect, radius, radius, bgPaint)

            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(46, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = (sizePx * 0.03f).coerceAtLeast(2f)
            }
            canvas.drawRoundRect(rect, radius, radius, strokePaint)

            if (subInitials != null) {
                // Draw custom glyph at top-center + compact initials below
                val glyphScale = when (label.length) {
                    1 -> 0.34f
                    2 -> 0.28f
                    else -> 0.23f
                }
                val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = fgColor
                    textSize = sizePx * glyphScale
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val initPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(220, Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
                    textSize = sizePx * 0.20f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val gFm = glyphPaint.fontMetrics
                val gCy = sizePx * 0.42f - (gFm.ascent + gFm.descent) / 2f
                canvas.drawText(label, sizePx / 2f, gCy, glyphPaint)

                val iFm = initPaint.fontMetrics
                val iCy = sizePx * 0.74f - (iFm.ascent + iFm.descent) / 2f
                canvas.drawText(subInitials.take(4), sizePx / 2f, iCy, initPaint)
            } else {
                val textScale = when (label.length) {
                    1 -> 0.46f
                    2 -> 0.40f
                    3 -> 0.32f
                    else -> 0.26f
                }
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = fgColor
                    textSize = sizePx * textScale
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val fm = textPaint.fontMetrics
                val cy = sizePx / 2f - (fm.ascent + fm.descent) / 2f
                canvas.drawText(label, sizePx / 2f, cy, textPaint)
            }
            return bmp
        }
    }
}
