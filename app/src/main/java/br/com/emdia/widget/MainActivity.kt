package br.com.emdia.widget

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.app.Dialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowInsets
import android.widget.*
import androidx.emoji2.emojipicker.EmojiPickerView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val store by lazy { Store(this) }
    private val ink = 0xff1d2032.toInt()
    private val muted = 0xff616476.toInt()
    private val blue = 0xff3848cf.toInt()
    private val tint = 0xffe9ebff.toInt()
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val locale = Locale.forLanguageTag("pt-BR")
    private val adapter = Rows()
    private lateinit var list: ListView
    private lateinit var menuButton: ImageButton
    private lateinit var date: TextView
    private var focusKey: String? = null
    private var picker: Dialog? = null

    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    private fun rounded(color: Int, radius: Int = 20) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun text(value: String, size: Int, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) typeface = medium
            includeFontPadding = false
        }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun strip() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun weight() = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
    private fun icon(drawable: Int, hint: String, action: () -> Unit) = ImageButton(this).apply {
        background = rounded(Color.WHITE, 24)
        setImageResource(drawable)
        contentDescription = hint
        setOnClickListener { action() }
    }
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        focusKey = saved?.getString("focus") ?: intent.getStringExtra("focus")
        val frame = FrameLayout(this)
        frame.setOnApplyWindowInsetsListener { v, insets ->
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        val content = column()
        frame.addView(content, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)),
            MATCH_PARENT, Gravity.CENTER_HORIZONTAL))
        val top = strip().apply { setPadding(dp(20), dp(18), dp(20), dp(12)) }
        top.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }, dp(42), dp(42))
        top.addView(text("Em dia", 30, bold = true).apply {
            setPadding(dp(10), 0, 0, 0)
            letterSpacing = -.045f
        }, weight())
        menuButton = icon(R.drawable.ic_menu, "Menu") { showMenu() }
        top.addView(menuButton, dp(48), dp(48))
        content.addView(top)
        date = text("", 15, muted).apply { setPadding(dp(22), 0, dp(22), dp(4)) }
        content.addView(date)
        list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            selector = ColorDrawable(Color.TRANSPARENT)
            setPadding(dp(20), 0, dp(20), dp(20))
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            adapter = this@MainActivity.adapter
        }
        content.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(frame)
    }

    private fun showMenu() {
        val popup = PopupMenu(this, menuButton, Gravity.END)
        val connected = store.account != null
        val demo = store.demo
        fun action(title: String, run: () -> Unit) {
            popup.menu.add(title).setOnMenuItemClickListener { run(); true }
        }
        if (!connected) action("Conectar conta Google") { settings(true) }
        else {
            action("Sincronizar agora") {
                Sync.now(this)
                toast("Sincronização solicitada")
            }
            if (store.error != null) action("Reconectar conta Google") { settings(true) }
        }
        action(if (demo == null) "Criar tarefa de teste" else "Remover tarefa de teste") {
            if (demo == null) store.createDemo() else store.removeDemo(demo.key)
            TodayWidget.render(this, 0)
            list.post { list.setSelection(0) }
        }
        action("Repetições mensais") { monthlyMenu() }
        action("Configurações") { settings() }
        popup.show()
    }

    private fun monthlyMenu() {
        val rules = store.monthly.sortedBy { it.day }
        if (rules.isEmpty()) return editMonthly(null)
        val labels = rules.map { "${it.title} · dia ${it.day}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Repetições mensais")
            .setItems(labels) { _, i -> editMonthly(rules[i]) }
            .setPositiveButton("Adicionar") { _, _ -> editMonthly(null) }
            .setNegativeButton("Fechar", null).show()
    }

    private fun editMonthly(rule: Monthly?) {
        val form = column().apply { setPadding(dp(24), dp(12), dp(24), dp(8)) }
        form.addView(text("Mostra a próxima data em Próximas até a tarefa aparecer no Google Tasks. A previsão vale só neste aparelho e não altera a série no Google.", 15, muted))
        fun field(label: String, value: String, numeric: Boolean): EditText {
            form.addView(text(label, 14, blue, true).apply { setPadding(0, dp(16), 0, dp(2)) })
            return EditText(this).apply {
                contentDescription = label
                isSingleLine = true
                inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
                setText(value)
                form.addView(this, MATCH_PARENT, WRAP_CONTENT)
            }
        }
        val name = field("Título no Google Tasks", rule?.title.orEmpty(), false)
        val number = field("Dia do mês (1 a 31)", rule?.day?.toString().orEmpty(), true)
        if (rule != null && store.account != null) {
            val last = rule.lastCompleted?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
            form.addView(text(when {
                last != null -> "Última tarefa concluída com esse título e dia tinha data de $last."
                rule.checked == null -> "Histórico ainda não sincronizado."
                else -> "Nenhuma conclusão encontrada nos últimos 3 meses."
            }, 14, muted))
        }
        val builder = AlertDialog.Builder(this).setTitle("Previsão mensal")
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton("Cancelar", null).setPositiveButton("Salvar", null)
        if (rule != null) builder.setNeutralButton("Remover") { _, _ -> store.removeRule(rule.id) }
        val dialog = builder.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val title = name.text.toString().trim()
            val day = number.text.toString().toIntOrNull()
            if (title.isEmpty()) {
                name.error = "Informe o título da tarefa"
            } else if (day == null || day !in 1..31) {
                number.error = "Escolha um dia entre 1 e 31"
            } else {
                val updated = when {
                    rule == null -> Monthly(title, day)
                    rule.day == day && rule.title == title -> store.monthly.find { it.id == rule.id } ?: return@setOnClickListener
                    else -> rule.copy(title = title, day = day, checked = null, lastCompleted = null)
                }
                if (store.saveRule(updated)) {
                    dialog.dismiss()
                    if (store.account != null) Sync.now(this)
                } else name.error = "Essa previsão já existe"
            }
        }
    }

    private fun settings(connect: Boolean = false) {
        startActivity(Intent(this, SettingsActivity::class.java).putExtra("connect", connect))
    }

    override fun onNewIntent(next: Intent) {
        super.onNewIntent(next)
        setIntent(next)
        picker?.dismiss()
        focusKey = next.getStringExtra("focus")
        render(true)
    }

    override fun onStart() {
        super.onStart()
        store.prefs.registerOnSharedPreferenceChangeListener(this)
        render(true)
        if (store.account != null && System.currentTimeMillis() - store.lastSync > 60_000) Sync.now(this)
    }

    override fun onStop() {
        store.prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onStop()
    }

    override fun onDestroy() {
        picker?.dismiss()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("focus", focusKey)
        super.onSaveInstanceState(out)
    }

    private val redraw = Runnable { if (!isFinishing && !isDestroyed) render(false) }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        if (key == "deckSize") return
        list.removeCallbacks(redraw)
        list.post(redraw)
    }

    private sealed interface Entry
    private data class Section(val name: String, val count: Int) : Entry
    private data class Task(val todo: Todo, val unsent: Boolean) : Entry
    private data class Note(val title: String, val detail: String = "") : Entry

    private fun render(scrollToTask: Boolean) {
        val today = LocalDate.now()
        date.text = today.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", locale))
            .replaceFirstChar { it.uppercase(locale) }
        val connected = store.account != null
        val (active, future) = store.agenda(today).partition { it.date <= today }
        val edits = store.edits.map { it.key }.toSet()
        val rows = mutableListOf<Entry>()
        rows.add(Section("Ativas", active.size))
        if (active.isEmpty()) rows.add(when {
            !connected -> Note("Nenhuma tarefa ativa", "Use o menu ⋮ para conectar o Google ou criar uma tarefa de teste.")
            store.error != null -> Note("Sincronização pendente", store.error.orEmpty())
            store.lastSync == 0L -> Note("Buscando tarefas…")
            else -> Note("Tudo em dia", "Nenhuma tarefa para hoje ou em atraso.")
        })
        active.forEach { rows.add(Task(it, it.key in edits)) }
        rows.add(Section("Próximas", future.size))
        if (future.isEmpty()) rows.add(Note("Nenhuma próxima tarefa sincronizada"))
        future.forEach { rows.add(Task(it, it.key in edits)) }
        adapter.items = rows
        adapter.notifyDataSetChanged()
        if (scrollToTask && focusKey != null) {
            val index = rows.indexOfFirst { it is Task && it.todo.key == focusKey }
            if (index >= 0) list.post { list.setSelectionFromTop(index, dp(60)) }
        }
    }

    private inner class Rows : BaseAdapter() {
        var items: List<Entry> = emptyList()
        override fun getCount() = items.size
        override fun getItem(i: Int) = items[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (items[position] is Task) 1 else 0
        override fun getView(i: Int, recycled: View?, parent: ViewGroup): View {
            val entry = items[i]
            if (entry is Task) return (recycled as? TaskRow ?: TaskRow()).apply { bind(entry) }
            return when (entry) {
                is Section -> strip().apply {
                    setPadding(dp(2), dp(24), 0, dp(12))
                    addView(text(entry.name, 22, bold = true).apply { letterSpacing = -.03f })
                    addView(text(entry.count.toString(), 13, blue, true).apply {
                        gravity = Gravity.CENTER
                        background = rounded(tint)
                        setPadding(dp(9), dp(3), dp(9), dp(3))
                    }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(9) })
                }
                is Note -> column().apply {
                    if (entry.detail.isEmpty()) {
                        setPadding(dp(2), dp(12), dp(2), dp(14))
                        addView(text(entry.title, 15, muted))
                    } else {
                        background = rounded(Color.WHITE)
                        setPadding(dp(20), dp(19), dp(20), dp(20))
                        addView(text(entry.title, 18, bold = true))
                        addView(text(entry.detail, 15, muted).apply { setPadding(0, dp(6), 0, 0) })
                    }
                }
                else -> error("Tipo de linha inválido")
            }
        }
    }

    private inner class TaskRow : FrameLayout(this@MainActivity) {
        private val row = strip()
        private val emoji = text("", 24).apply { gravity = Gravity.CENTER }
        private val title = text("", 17, bold = true)
        private val subtitle = text("", 14)
        private val check = icon(R.drawable.check, "Concluir") {}
        init {
            setPadding(0, 0, 0, dp(9))
            addView(row, MATCH_PARENT, WRAP_CONTENT)
            row.setPadding(dp(12), dp(14), dp(10), dp(14))
            row.addView(emoji, dp(49), dp(49))
            val body = column().apply {
                setPadding(dp(13), 0, dp(6), 0)
                addView(title)
                addView(subtitle.apply { setPadding(0, dp(5), 0, 0) })
            }
            row.addView(body, weight())
            check.background = null
            row.addView(check, dp(48), dp(48))
        }

        fun bind(entry: Task) {
            val todo = entry.todo
            val today = LocalDate.now()
            val late = todo.date < today
            val upcoming = todo.date > today
            val preview = todo.list == Monthly.PREVIEW
            row.background = rounded(Color.WHITE).apply {
                if (todo.key == focusKey) setStroke(dp(2), blue)
            }
            emoji.text = todo.emoji
            emoji.contentDescription = "Trocar emoji de ${todo.title}"
            emoji.background = rounded(when {
                late -> 0xffffefea.toInt()
                upcoming -> 0xffeff0ff.toInt()
                else -> 0xffe8f6ed.toInt()
            }, 15)
            title.text = todo.title
            subtitle.text = todo.whenDue(today) + when {
                preview -> " · Previsão mensal"
                entry.unsent -> " · Emoji não sincronizado"
                else -> ""
            }
            subtitle.setTextColor(when {
                late -> 0xffb22532.toInt()
                upcoming -> muted
                else -> 0xff146a41.toInt()
            })
            row.setOnClickListener {
                if (preview) store.monthly.find { it.id == todo.id }?.let { editMonthly(it) }
                else pick(todo)
            }
            emoji.setOnClickListener { pick(todo) }
            check.visibility = if (upcoming || preview) View.GONE else View.VISIBLE
            check.contentDescription = "Concluir ${todo.title}"
            check.setOnClickListener {
                if (todo.list == Store.DEMO_LIST) store.removeDemo(todo.key)
                else if (store.markDone(store.session ?: return@setOnClickListener, todo.key)) {
                    Sync.now(this@MainActivity)
                }
                TodayWidget.render(this@MainActivity)
            }
        }
    }

    private fun pick(todo: Todo) {
        val owner = store.session
        val dialog = Dialog(this)
        picker = dialog
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val body = column().apply {
            background = rounded(Color.WHITE, 26)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val header = strip()
        header.addView(text(todo.emoji, 26).apply { gravity = Gravity.CENTER }, dp(48), dp(48))
        header.addView(text(todo.title, 18, bold = true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, weight())
        header.addView(icon(R.drawable.ic_close, "Fechar") { dialog.dismiss() }, dp(44), dp(44))
        body.addView(header)
        body.addView(text(if (todo.list == Monthly.PREVIEW) "Este emoji vale só para a previsão neste aparelho."
            else if (todo.list == Store.DEMO_LIST) "O emoji de teste fica só neste aparelho."
            else "O emoji será salvo na descrição do Google Tasks.", 14, muted).apply {
            setPadding(dp(6), dp(8), dp(6), dp(15))
        })
        val config = android.content.res.Configuration(resources.configuration).apply { setLocale(this@MainActivity.locale) }
        val choices = EmojiPickerView(android.view.ContextThemeWrapper(
            createConfigurationContext(config), R.style.Theme_EmDia)).apply {
            emojiGridColumns = 7
            setOnEmojiPickedListener { item ->
                if (store.chooseEmoji(owner, todo.key, item.emoji)) {
                    TodayWidget.render(this@MainActivity)
                    if (todo.list != Store.DEMO_LIST && todo.list != Monthly.PREVIEW) Sync.now(this@MainActivity)
                    dialog.dismiss()
                } else toast("Não foi possível alterar este emoji.")
            }
        }
        body.addView(choices, MATCH_PARENT, minOf(dp(410), (resources.displayMetrics.heightPixels * .48f).toInt()))
        dialog.setContentView(body)
        dialog.setOnDismissListener { picker = null }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(minOf(dp(550), resources.displayMetrics.widthPixels), WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
