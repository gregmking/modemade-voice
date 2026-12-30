package com.gregmking.modemade.voice

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

/** Starts and finishes from the home screen. What happens in between is on the pill. */
class DictateWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = manager.updateAppWidget(ids, views(context))

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TOGGLE) return super.onReceive(context, intent)
        // It ended without a word. The next tap opens the app, which can say why.
        if (!DictationService.toggle()) show(context)
    }

    companion object {
        private const val TOGGLE = "toggle"
        private const val WORD_SP = 19f
        private const val WORD_MOST_DP = 22f

        fun of(context: Context) = ComponentName(context, DictateWidget::class.java)

        fun placed(context: Context) = AppWidgetManager.getInstance(context)?.getAppWidgetIds(of(context))?.isNotEmpty() == true

        fun show(context: Context) {
            if (placed(context)) AppWidgetManager.getInstance(context).updateAppWidget(of(context), views(context))
        }

        fun views(context: Context) = RemoteViews(mapOf(SizeF(40f, 40f) to view(context, R.layout.widget), SizeF(130f, 40f) to view(context, R.layout.widget_wide)))

        /** The skin draws the button waiting and [busy]. The wide one has the time, once the microphone has been on [since]. */
        internal fun view(
            context: Context, layout: Int, busy: Boolean = DictationService.recording.value, since: Long? = DictationService.listeningSince.value,
        ) = RemoteViews(context.packageName, layout).apply {
            setViewVisibility(R.id.ready, if (busy) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.busy, if (busy) View.VISIBLE else View.GONE)
            // The word doesn't get shorter in larger text, and the widget may be two cells wide.
            setTextViewTextSize(R.id.word, TypedValue.COMPLEX_UNIT_SP, minOf(WORD_SP, WORD_MOST_DP / context.resources.configuration.fontScale))
            setViewVisibility(R.id.time, if (since == null) View.GONE else View.VISIBLE)
            setChronometer(R.id.time, since ?: 0L, null, since != null)
            setContentDescription(R.id.button, context.getString(if (busy) R.string.stop else R.string.dictate))
            setOnClickPendingIntent(
                R.id.button,
                if (DictationService.connected.value) PendingIntent.getBroadcast(
                    context, 0, Intent(context, DictateWidget::class.java).setAction(TOGGLE), PendingIntent.FLAG_IMMUTABLE,
                ) else PendingIntent.getActivity(context, 0, DictateActivity.intent(context), PendingIntent.FLAG_IMMUTABLE),
            )
        }
    }
}
