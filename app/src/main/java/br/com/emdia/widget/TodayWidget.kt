package br.com.emdia.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import android.util.SizeF
import android.widget.RemoteViewsService
import java.time.LocalDate
import java.time.ZoneId

class TodayWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            DONE -> {
                val owner = intent.getStringExtra("owner") ?: return
                val key = intent.getStringExtra("key") ?: return
                val store = Store(context)
                if (owner == Store.DEMO_LIST) {
                    if (store.removeDemo(key)) render(context, 0)
                } else if (store.markDone(owner, key)) {
                    render(context, intent.getIntExtra("position", 0))
                    Sync.now(context)
                }
            }
            ROLLOVER, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle
    ) = render(context)

    private fun refresh(context: Context) {
        render(context)
        if (Store(context).account != null) {
            Sync.schedule(context)
            Sync.now(context)
        }
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarm(context))
    }

    companion object {
        internal const val DONE = "br.com.emdia.widget.DONE"
        private const val ROLLOVER = "br.com.emdia.widget.ROLLOVER"

        private fun alarm(c: Context) = PendingIntent.getBroadcast(c, 0,
            Intent(c, TodayWidget::class.java).setAction(ROLLOVER), PendingIntent.FLAG_IMMUTABLE)

        fun row(c: Context, todo: Todo, owner: String, dark: Boolean, index: Int, total: Int, compact: Boolean): RemoteViews =
            RemoteViews(c.packageName, if (compact) R.layout.task_compact else R.layout.task).apply {
                val day = LocalDate.now()
                val style = CardStyle(dark, todo.date < day)
                setInt(R.id.card, "setBackgroundResource", style.paper)
                setImageViewResource(R.id.circle, style.check)
                setTextViewText(R.id.emoji, todo.emoji)
                setTextViewText(R.id.title, todo.title)
                setTextColor(R.id.title, style.ink)
                setTextViewText(R.id.due, todo.whenDue(day))
                setTextColor(R.id.due, style.dateColor)
                setInt(R.id.due, "setBackgroundResource", style.badge)
                setTextViewText(R.id.count, "${index + 1} de $total")
                setTextColor(R.id.count, style.muted)
                setContentDescription(R.id.circle, "Concluir ${todo.title}")
                val target = if (todo.list == Store.DEMO_LIST) Store.DEMO_LIST else owner
                val extras = Intent().putExtra("owner", target).putExtra("key", todo.key).putExtra("position", index)
                if (total == 1) {
                    val action = Intent(c, TodayWidget::class.java).setAction(DONE)
                        .setData(Uri.parse("emdia://done").buildUpon().appendPath(owner).appendPath(todo.key).build())
                        .putExtras(extras)
                    val open = openTask(c, todo.key).setData(action.data)
                    setOnClickPendingIntent(R.id.card, PendingIntent.getActivity(c, 3, open,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                    setOnClickPendingIntent(R.id.circle, PendingIntent.getBroadcast(c, 2, action,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                } else {
                    setOnClickFillInIntent(R.id.card, Intent().putExtra("key", todo.key))
                    setOnClickFillInIntent(R.id.circle, extras.putExtra("complete", true))
                }
            }

        @Suppress("DEPRECATION")
        fun render(context: Context, position: Int? = null) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isEmpty()) return
            val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
            context.getSystemService(AlarmManager::class.java).set(
                AlarmManager.RTC, midnight.toInstant().toEpochMilli(), alarm(context))
            val store = Store(context)
            val owner = store.session.orEmpty()
            val todos = store.visible()
            val dark = store.darkCards
            // StackView can keep an out-of-range position after a remote deletion.
            val previousCount = store.prefs.getInt("deckSize", 0)
            val resetPosition = todos.isNotEmpty() &&
                (position != null || todos.size < previousCount || previousCount == 0 || todos.size == 1)
            val tap = PendingIntent.getActivity(context, 1,
                Intent(context, WidgetTapActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // The launcher chooses a layout for each instance and orientation.
            val largeList = todos.size > 50
            // There is nothing to swipe with fewer than two tasks. Removing the
            // StackView also clears any old items recycled by the launcher.
            fun deck(compact: Boolean): RemoteViews {
                if (todos.size <= 1) return RemoteViews(context.packageName, R.layout.widget_single).apply {
                    removeAllViews(R.id.single)
                    if (todos.isNotEmpty()) addView(R.id.single, row(context, todos.first(), owner, dark, 0, 1, compact))
                }
                return RemoteViews(context.packageName, R.layout.widget).apply {
                    setPendingIntentTemplate(R.id.tasks, tap)
                    if (largeList) {
                        val intent = Intent(context, RowsService::class.java)
                            .setData(Uri.parse("emdia://rows/$compact")).putExtra("compact", compact)
                        setRemoteAdapter(R.id.tasks, intent)
                    } else {
                        val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(2)
                        todos.forEachIndexed { i, task ->
                            items.addItem(i.toLong(), row(context, task, owner, dark, i, todos.size, compact))
                        }
                        setRemoteAdapter(R.id.tasks, items.build())
                    }
                    if (resetPosition) setDisplayedChild(R.id.tasks, (position ?: 0).coerceIn(todos.indices))
                }
            }
            val views = RemoteViews(mapOf(
                SizeF(100f, 40f) to deck(true),
                SizeF(100f, 142f) to deck(false)
            ))
            manager.updateAppWidget(ids, views)
            if (previousCount != todos.size) store.prefs.edit().putInt("deckSize", todos.size).apply()
            if (largeList) manager.notifyAppWidgetViewDataChanged(ids, R.id.tasks)
        }
    }
}

@Suppress("DEPRECATION")
class RowsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent) = object : RemoteViewsFactory {
        private var todos = emptyList<Todo>()
        private var owner = ""
        private var dark = false
        override fun onCreate() = onDataSetChanged()
        override fun onDataSetChanged() {
            val store = Store(applicationContext)
            owner = store.session.orEmpty()
            dark = store.darkCards
            todos = store.visible()
        }
        override fun getViewAt(i: Int) = todos.getOrNull(i)?.let {
            TodayWidget.row(applicationContext, it, owner, dark, i, todos.size, intent.getBooleanExtra("compact", false))
        }
        override fun getCount() = todos.size
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 1
        override fun hasStableIds() = false
        override fun getLoadingView(): RemoteViews? = null
        override fun onDestroy() { todos = emptyList() }
    }
}

internal fun openTask(context: Context, key: String) = Intent(context, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    .putExtra("focus", key)

// A collection has one PendingIntent template. Route the two tap targets
// separately without launching the main screen for the completion button.
class WidgetTapActivity : android.app.Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val key = intent.getStringExtra("key")
        if (saved == null && key != null) {
            if (intent.getBooleanExtra("complete", false)) {
                sendBroadcast(Intent(this, TodayWidget::class.java).setAction(TodayWidget.DONE)
                    .putExtra("key", key).putExtra("owner", intent.getStringExtra("owner"))
                    .putExtra("position", intent.getIntExtra("position", 0)))
            } else startActivity(openTask(this, key))
        }
        finish()
    }
}
