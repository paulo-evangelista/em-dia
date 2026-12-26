package br.com.emdia.widget

import android.accounts.AccountManager
import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.*
import android.view.WindowInsets
import android.widget.*
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import java.text.DateFormat
import java.util.Date

class SettingsActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val store by lazy { Store(this) }
    private val client by lazy { Identity.getAuthorizationClient(this) }
    private var chosen: String? = null
    private val blue = 0xff3848cf.toInt()
    private val ink = 0xff18192b.toInt()
    private val gray = 0xff5a5d70.toInt()
    private val subtle = 0xffeaeaf0.toInt()
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private lateinit var status: TextView
    private lateinit var connect: TextView
    private lateinit var leave: TextView
    private lateinit var demoButton: TextView
    private lateinit var light: TextView
    private lateinit var dark: TextView
    private lateinit var wallpaper: Wallpaper
    private lateinit var examples: FrameLayout
    private lateinit var preview: FrameLayout
    private lateinit var size1: TextView
    private lateinit var size2: TextView
    private var compact = false

    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Int, color: Int = ink) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        includeFontPadding = false
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    private fun button(value: String, bg: Int, fg: Int, action: () -> Unit) =
        label(value, 16, fg).apply {
            typeface = medium
            gravity = Gravity.CENTER
            minHeight = dp(52)
            background = shape(bg, 32)
            foreground = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x25000000),
                null, shape(Color.WHITE, 32))
            isFocusable = true
            setOnClickListener { action() }
        }
    private fun LinearLayout.block(view: View, top: Int = 0, height: Int = WRAP_CONTENT) {
        addView(view, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { topMargin = dp(top) })
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        chosen = saved?.getString("chosen")
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(26), dp(24), dp(22))
        }
        scroll.addView(content, FrameLayout.LayoutParams(
            minOf(resources.displayMetrics.widthPixels, dp(560)), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(button("←", subtle, ink) { finish() }.apply {
            textSize = 25f
            contentDescription = "Voltar"
        }, dp(44), dp(44))
        head.addView(label("Configurações", 26).apply {
            letterSpacing = -.04f
            typeface = medium
            setPadding(dp(11), 0, 0, 0)
        })
        content.block(head)

        val caption = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        caption.addView(label("Prévia do widget", 16).apply { typeface = medium },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        compact = saved?.getBoolean("compact") ?: false
        size1 = button("4 × 1", subtle, gray) { selectSize(true) }
        size2 = button("4 × 2", subtle, gray) { selectSize(false) }
        val sizes = LinearLayout(this).apply {
            background = shape(subtle, 26)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(size1, dp(66), dp(38))
            addView(size2, dp(66), dp(38))
        }
        caption.addView(sizes)
        content.block(caption, 16)

        preview = FrameLayout(this).apply {
            background = shape(blue, 24)
            clipToOutline = true
        }
        wallpaper = Wallpaper(this)
        preview.addView(wallpaper, MATCH_PARENT, MATCH_PARENT)
        examples = FrameLayout(this).apply {
            setPadding(dp(19), dp(17), dp(19), dp(17))
        }
        preview.addView(examples, FrameLayout.LayoutParams(MATCH_PARENT, dp(218), Gravity.CENTER_VERTICAL))
        content.block(preview, 12, dp(218))

        val palette = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        palette.addView(label("Cor do cartão", 16).apply { typeface = medium },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        light = button("Claro", subtle, ink) { chooseTheme(false) }
        dark = button("Escuro", subtle, ink) { chooseTheme(true) }
        val choices = LinearLayout(this).apply {
            background = shape(subtle, 26)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(light, dp(78), dp(42))
            addView(dark, dp(78), dp(42))
        }
        palette.addView(choices)
        content.block(palette, 16)
        demoButton = button("", 0xffe5e8ff.toInt(), blue) {
            val demo = store.demo
            if (demo == null) store.createDemo() else store.removeDemo(demo.key)
            TodayWidget.render(this, 0)
            val installed = getSystemService(AppWidgetManager::class.java)
                .getAppWidgetIds(ComponentName(this, TodayWidget::class.java)).isNotEmpty()
            message(when {
                demo != null -> "Tarefa de teste removida"
                installed -> "Tarefa de teste adicionada ao widget"
                else -> "Tarefa criada. Toque em Adicionar widget para vê-la."
            })
        }
        content.block(demoButton, 16)
        content.block(label("Deslize na vertical para trocar de cartão e toque no ✓ para concluir. Para usar 4 × 1, reduza a altura do widget na tela inicial.", 15, gray), 14)
        content.block(View(this).apply { setBackgroundColor(0xffdcdce3.toInt()) }, 24, dp(1))
        status = label("", 15, gray)
        content.block(status, 20)
        connect = button("", blue, Color.WHITE) {
            val email = store.account
            when {
                email == null -> chooseAccount()
                store.error != null -> authorize(email)
                else -> {
                    Sync.now(this)
                    message("Sincronização solicitada")
                }
            }
        }
        content.block(connect, 16)
        content.block(button("Adicionar widget", 0xffe5e8ff.toInt(), blue) { addWidget() }, 10)
        leave = button("Desconectar conta", Color.TRANSPARENT, gray) { disconnect() }
        content.block(leave, 6)
        setContentView(scroll)
        showTheme()
        updateStatus()
        if (saved == null && intent.getBooleanExtra("connect", false)) connect.performClick()
    }

    private fun chooseTheme(dark: Boolean) {
        store.prefs.edit().putBoolean("darkCards", dark).apply()
        showTheme()
        TodayWidget.render(this)
    }

    private fun selectSize(small: Boolean) {
        compact = small
        showTheme()
    }

    private fun showTheme() {
        for (choice in listOf(size1, size2)) {
            choice.isSelected = (choice == size1) == compact
            choice.background = shape(if (choice.isSelected) Color.WHITE else subtle, 24)
            choice.setTextColor(if (choice.isSelected) blue else gray)
        }
        val height = dp(if (compact) 132 else 218)
        examples.layoutParams = examples.layoutParams.apply { this.height = height }
        preview.layoutParams = preview.layoutParams.apply { this.height = height }
        val useDark = store.darkCards
        wallpaper.light = useDark
        for (choice in listOf(light, dark)) {
            choice.isSelected = (choice == dark) == useDark
            choice.background = shape(if (choice.isSelected) Color.WHITE else subtle, 24)
            choice.setTextColor(if (choice.isSelected) blue else gray)
        }
        examples.removeAllViews()
        val day = java.time.LocalDate.now()
        val samples = listOf(
            Todo("preview", "1", getString(R.string.sample_0), day.minusDays(1), "🌱"),
            Todo("preview", "2", getString(R.string.sample_1), day, "✉️"),
            Todo("preview", "3", getString(R.string.sample_2), day, "☕")
        )
        val deck = StackView(this)
        deck.adapter = object : BaseAdapter() {
            override fun getCount() = samples.size
            override fun getItem(position: Int) = samples[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, old: View?, parent: android.view.ViewGroup): View {
                val card = old ?: layoutInflater.inflate(if (compact) R.layout.task_compact else R.layout.task, parent, false)
                card.showCard(samples[position], position, samples.size, useDark)
                card.findViewById<ImageView>(R.id.circle).setOnClickListener { deck.showNext() }
                return card
            }
        }
        examples.addView(deck, MATCH_PARENT, MATCH_PARENT)
    }

    private fun updateStatus() {
        val email = store.account
        demoButton.text = if (store.demo == null) "Criar tarefa de teste" else "Remover tarefa de teste"
        leave.visibility = if (email == null) View.GONE else View.VISIBLE
        connect.text = when {
            email == null -> "Conectar conta Google"
            store.error != null -> "Reconectar conta Google"
            else -> "Sincronizar agora"
        }
        val synced = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        status.text = if (email == null) "Sem marcador, a tarefa usa 📌. Escolha um emoji na lista para salvá-lo na descrição do Google Tasks."
        else listOfNotNull(email, store.error, when {
            store.pending.isNotEmpty() -> "Conclusões aguardando envio: ${store.pending.size}"
            store.lastSync != 0L -> "Última sincronização em ${synced.format(Date(store.lastSync))}"
            store.error == null -> "Aguardando sincronização…"
            else -> null
        }).joinToString("\n")
    }

    private fun addWidget() {
        val manager = getSystemService(AppWidgetManager::class.java)
        if (!manager.isRequestPinAppWidgetSupported ||
            !manager.requestPinAppWidget(ComponentName(this, TodayWidget::class.java), null, null)) {
            message("Pressione a tela inicial e escolha Widgets → Em dia.")
        }
    }

    @Suppress("DEPRECATION")
    private fun chooseAccount() {
        val intent = AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"),
            "Conta do Google Tasks", null, null, null)
        runCatching { startActivityForResult(intent, 1) }.onFailure {
            message("Adicione uma conta Google nas configurações do Android.")
        }
    }

    private fun authorize(email: String) {
        chosen = email
        client.authorize(authorization(email))
            .addOnSuccessListener(this) { handle(it) }
            .addOnFailureListener(this) { authError(it) }
    }

    @Suppress("DEPRECATION")
    private fun handle(result: AuthorizationResult) {
        if (result.hasResolution()) {
            runCatching {
                startIntentSenderForResult(result.pendingIntent!!.intentSender, 2, null, 0, 0, 0)
            }.onFailure { authError(it) }
        } else if (TASK_SCOPE in result.grantedScopes && result.accessToken != null) {
            val email = chosen ?: return
            if (store.account != null && store.account != email) return
            store.connect(email)
            Sync.schedule(this)
            Sync.now(this)
            updateStatus()
            if (intent.getBooleanExtra("connect", false)) finish()
        } else message("Autorize o acesso ao Google Tasks para continuar.")
    }

    private fun authError(error: Throwable) {
        val code = (error as? ApiException)?.statusCode
        val description = when (code) {
            10 -> "Confira o pacote e a assinatura SHA-1 no cliente OAuth Android do Google Cloud."
            7 -> "Confira a conexão com a internet e tente novamente."
            else -> "Confira o acesso da conta ao Google Tasks e tente novamente."
        }
        AlertDialog.Builder(this).setTitle("Não foi possível conectar")
            .setMessage(description + (code?.let { " (Código $it)" } ?: ""))
            .setPositiveButton("OK", null).show()
    }

    @Deprecated("Android activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) {
            if (requestCode == 2 && data != null) {
                runCatching { client.getAuthorizationResultFromIntent(data) }
                    .onFailure { if ((it as? ApiException)?.statusCode != 16) authError(it) }
            }
            return
        }
        when (requestCode) {
            1 -> data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.let { authorize(it) }
            2 -> runCatching { client.getAuthorizationResultFromIntent(data) }
                .onSuccess { handle(it) }.onFailure { authError(it) }
        }
    }

    private fun disconnect() {
        val warning = if (store.pending.isEmpty() && store.edits.isEmpty()) "As tarefas salvas neste aparelho serão removidas."
            else "Há alterações que ainda não foram enviadas. Se desconectar agora, elas serão perdidas."
        AlertDialog.Builder(this).setTitle("Desconectar conta?").setMessage(warning)
            .setNegativeButton("Cancelar", null).setPositiveButton("Desconectar") { _, _ ->
                chosen = null
                Sync.stop(this)
                store.disconnect()
                TodayWidget.render(this)
                updateStatus()
            }.show()
    }

    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("chosen", chosen)
        outState.putBoolean("compact", compact)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        store.prefs.registerOnSharedPreferenceChangeListener(this)
        updateStatus()
    }

    override fun onStop() {
        store.prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onStop()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) = updateStatus()
}
