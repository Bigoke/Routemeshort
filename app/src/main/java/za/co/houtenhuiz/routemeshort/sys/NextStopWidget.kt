package za.co.houtenhuiz.routemeshort.sys

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import za.co.houtenhuiz.routemeshort.MainActivity
import za.co.houtenhuiz.routemeshort.R
import za.co.houtenhuiz.routemeshort.core.*
import za.co.houtenhuiz.routemeshort.data.Store
import za.co.houtenhuiz.routemeshort.nav.NavSession
import za.co.houtenhuiz.routemeshort.ui.Lang
import za.co.houtenhuiz.routemeshort.ui.tr
import java.time.LocalDate

/** Home screen widget: the next stop, when you get there, and a button that starts navigation. */
class NextStopWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { runCatching { m.updateAppWidget(ids, view(c)) } }

    companion object {
        const val START = "za.co.houtenhuiz.routemeshort.START"
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        private var pending: Runnable? = null

        /** Called after every change; several changes close together give one update. */
        fun refresh(c: Context) {
            pending?.let { main.removeCallbacks(it) }
            pending = Runnable {
                runCatching {
                    val m = AppWidgetManager.getInstance(c) ?: return@Runnable; val me = ComponentName(c, NextStopWidget::class.java)
                    if (m.getAppWidgetIds(me).isNotEmpty()) m.updateAppWidget(me, view(c))
                }
            }.also { main.postDelayed(it, 800) }
        }

        fun view(c: Context): RemoteViews {
            val store = Store.get(c); val s = store.settings.value; Lang.use(s.lang)
            val today = LocalDate.now().toEpochDay()
            val t = store.trips.value.filter { x -> x.days().any { it >= today } && x.stops.any { !it.closed && it.active } }.minByOrNull { x -> x.days().first { it >= today } }
            val v = RemoteViews(c.packageName, R.layout.widget_next)
            val day = t?.days()?.firstOrNull { d -> d >= today && t.stopsOn(d).any { it.active && !it.closed } }
            if (t == null || day == null) {
                v.setTextViewText(R.id.w_title, "Route Me Short"); v.setTextViewText(R.id.w_stop, tr("No route planned")); v.setTextViewText(R.id.w_info, tr("Tap to plan one")); v.setViewVisibility(R.id.w_go, View.GONE)
            } else {
                val start = NavSession.dayStart(day)
                val tf = if (t.mode == TravelMode.WALK) Traffic.NONE else Traffic(s.basePercent, s.peakPercent, LocalDate.ofEpochDay(day).dayOfWeek.value <= 5)
                val plan = Timeline.build(t, day, tf, start, if (t.startedAt[day] != null && day == today) (System.currentTimeMillis() - start) / 1000.0 else null)
                val r = plan.rows.firstOrNull { !it.stop.closed }
                val left = plan.rows.count { !it.stop.closed }
                v.setTextViewText(R.id.w_title, t.name); v.setTextViewText(R.id.w_stop, r?.stop?.name ?: "")
                v.setTextViewText(R.id.w_info, listOfNotNull(r?.let { Fmt.clock(it.arrive) }, if (day == today) null else LocalDate.ofEpochDay(day).let { "%02d/%02d/%d".format(it.dayOfMonth, it.monthValue, it.year) }, tr(if (left == 1) "1 stop left" else "$left stops left")).joinToString("\u2002·\u2002"))
                val ready = day == today && day in t.optimised
                v.setViewVisibility(R.id.w_go, if (ready) View.VISIBLE else View.GONE); v.setTextViewText(R.id.w_go, tr(if (t.startedAt[day] != null) "Continue" else "Start"))
                if (ready) v.setOnClickPendingIntent(R.id.w_go, open(c, 2, Intent(START).putExtra("trip", t.id).putExtra("day", day)))
            }
            v.setOnClickPendingIntent(R.id.w_root, open(c, 1, Intent(Intent.ACTION_MAIN)))
            return v
        }

        private fun open(c: Context, n: Int, i: Intent) = PendingIntent.getActivity(c, n, i.setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
