package br.com.emdia.widget

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class WidgetTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = Store(context)
    private val account = "fixture@example.invalid"
    private val day = LocalDate.now()
    private val today = Todo("home", "1", "Regar as plantas", day)
    private val tasks = listOf(
        today.copy(list = "work", id = "2", title = "Enviar a proposta", date = day.minusDays(2)),
        today,
        today.copy(id = "3", title = "Comprar café"),
        today.copy(id = "4", title = "Buscar a encomenda"),
        today.copy(id = "5", title = "Devolver os livros"),
        today.copy(id = "6", title = "Só amanhã", date = day.plusDays(1))
    )

    @Before fun emulatorOnly() {
        assumeTrue(Build.FINGERPRINT.contains("sdk") || Build.MODEL.contains("sdk"))
        assumeTrue(store.account == null || store.account == account)
    }

    private fun seed() {
        store.disconnect()
        store.connect(account)
        store.replace(store.session!!, tasks)
    }

    @Test fun demoWithNoAccountAndStaleTap() {
        store.disconnect()
        try {
            store.createDemo()
            store.createDemo()
            val first = Store(context).visible().single()
            assertEquals(Store.DEMO_LIST, first.list)
            assertEquals(day, first.date)
            assertTrue(store.removeDemo(first.key))
            assertTrue(store.visible().isEmpty())
            store.createDemo()
            assertFalse(store.removeDemo(first.key))
            assertNotNull(store.demo)
            assertTrue(store.pending.isEmpty())
        } finally { store.disconnect() }
    }

    @Test fun demoSurvivesRefreshAndNeverEntersGoogleQueue() {
        seed()
        try {
            val owner = store.session!!
            val real = store.visible()
            store.createDemo()
            val demo = store.visible().first()
            assertEquals(Store.DEMO_LIST, demo.list)
            assertFalse(store.markDone(owner, demo.key))
            assertTrue(store.pending.isEmpty())
            store.replace(owner, tasks)
            assertEquals(listOf(demo) + real, store.visible())
            assertTrue(store.removeDemo(demo.key))
            assertEquals(real, store.visible())
            assertTrue(store.pending.isEmpty())
        } finally { store.disconnect() }
    }

    @Test fun previewOnlyUntilGoogleOccurrenceArrives() {
        seed()
        try {
            val owner = store.session!!
            val rule = Monthly("Conta mensal", day.plusDays(1).dayOfMonth)
            assertTrue(store.saveRule(rule))
            assertFalse(store.saveRule(Monthly(rule.title, rule.day)))
            val preview = store.agenda(day).single { it.list == Monthly.PREVIEW }
            assertFalse(store.markDone(owner, preview.key))
            assertTrue(store.chooseEmoji(owner, preview.key, "📚"))
            assertTrue(store.edits.isEmpty())
            assertEquals(5, store.visible().size)
            val real = preview.copy(list = "home", id = "new")
            store.replace(owner, tasks + real)
            assertEquals(real, store.agenda(day).single { it.title == rule.title })
            assertEquals(5, store.visible().size)
            store.replace(owner, listOf(real.copy(date = day)))
            assertEquals(real.key, store.visible().single().key)
            assertTrue(store.markDone(owner, real.key))
            assertEquals(real.key, store.pending.single().key)
            store.removeRule(rule.id)
            assertTrue(store.monthly.isEmpty())
        } finally { store.disconnect() }
    }

    @Test fun offlineThenOnline() {
        seed()
        try {
            val owner = store.session!!
            assertTrue(store.markDone(owner, today.key))
            assertFalse(store.markDone(owner, today.key))
            assertFalse(store.markDone(owner, tasks.last().key))
            assertThrows(IOException::class.java) {
                reconcile(store, owner, TasksApi { _, _, _ -> throw IOException("offline") })
            }
            val restored = Store(context)
            assertEquals(listOf(today), restored.pending)
            assertEquals(4, restored.visible().size)
            val requests = mutableListOf<String>()
            reconcile(restored, owner, TasksApi { path, patch, _ ->
                requests.add(path)
                when {
                    patch != null -> JSONObject("""{"status":"completed"}""")
                    path.contains("/1?") -> JSONObject("""{"due":"$day","status":"needsAction","etag":"v1"}""")
                    else -> JSONObject()
                }
            })
            assertEquals("lists/home/tasks/1", requests[1])
            assertTrue(restored.pending.isEmpty())
            assertTrue(restored.visible().isEmpty())
        } finally { store.disconnect() }
    }

    @Test fun rejectedItemDoesNotBlockOtherCompletions() {
        seed()
        try {
            val owner = store.session!!
            assertTrue(store.markDone(owner, today.key))
            assertTrue(store.markDone(owner, tasks[2].key))
            var accepted = 0
            reconcile(store, owner, TasksApi { path, patch, _ ->
                when {
                    path.contains("?fields=status") -> JSONObject("""{"due":"$day","status":"needsAction","etag":"v1"}""")
                    path.endsWith("/1") -> throw HttpError(403, "forbidden")
                    patch != null -> {
                        accepted++
                        JSONObject().put("status","completed")
                    }
                    path.startsWith("users/") -> JSONObject("""{"items":[{"id":"home"}]}""")
                    else -> JSONObject("""{"items":[{"id":"1","status":"needsAction","due":"$day"}]}""")
                }
            })
            assertEquals(1, accepted)
            assertEquals(today.key, store.visible().single().key)
            assertTrue(store.pending.isEmpty())
            assertNotNull(store.error)
        } finally { store.disconnect() }
    }

    @Test fun canChangeFutureEmojiOfflineAndConfirmItFromServer() {
        seed()
        try {
            val owner = store.session!!
            val future = tasks.last()
            assertTrue(store.chooseEmoji(owner, future.key, "👩🏽‍💻"))
            store.replace(owner, tasks)
            assertEquals("👩🏽‍💻", Store(context).allOpen().last().emoji)
            assertEquals(1, store.edits.size)
            assertFalse(store.visible().any { it.key == future.key })
            store.replace(owner, tasks.dropLast(1) + future.copy(icon = "👩🏽‍💻"))
            assertTrue(store.edits.isEmpty())
            assertEquals("👩🏽‍💻", store.allOpen().last().emoji)
            assertFalse(store.chooseEmoji("another account", future.key, "🌱"))
        } finally { store.disconnect() }
    }

    @Test fun demoEmojiIsLocal() {
        store.disconnect()
        try {
            store.createDemo()
            val demo = store.demo!!
            assertTrue(store.chooseEmoji(null, demo.key, "⏰"))
            assertEquals("⏰", Store(context).visible().single().emoji)
            assertTrue(store.edits.isEmpty())
        } finally { store.disconnect() }
    }

    @Test fun manualEditPreservesNotesAndReadsOtherDevice() {
        seed()
        try {
            val owner = store.session!!
            val item = JSONObject().put("id", "1").put("title", today.title)
                .put("status", "needsAction").put("due", day.toString())
                .put("etag", "version").put("notes", "Manter esta nota")
            var writes = 0
            val api = TasksApi { path, patch, version ->
                when {
                    path.startsWith("users/") -> JSONObject("""{"items":[{"id":"home"}]}""")
                    patch == null -> JSONObject().put("items", org.json.JSONArray().put(item))
                    else -> {
                        writes++
                        assertEquals("version", version)
                        assertEquals(1, patch.length())
                        assertEquals("Manter esta nota\nemdia:[1F331]", patch.getString("notes"))
                        item.put("notes", patch.getString("notes"))
                    }
                }
            }
            reconcile(store, owner, api)
            assertEquals(0, writes)
            assertEquals("📌", store.visible().single().emoji)
            assertTrue(store.chooseEmoji(owner, today.key, "🌱"))
            reconcile(store, owner, api)
            assertTrue(store.edits.isEmpty())
            assertEquals("🌱", store.visible().single().emoji)
            item.put("notes", "Nova nota\nemdia:[1F4DA]")
            reconcile(store, owner, api)
            assertEquals("📚", store.visible().single().emoji)
            assertEquals(1, writes)
        } finally { store.disconnect() }
    }

    @Test fun staleWidgetCannotAffectNewSession() {
        seed()
        try {
            val old = store.session!!
            seed()
            assertFalse(store.markDone(old, today.key))
            store.replace(old, emptyList())
            assertEquals(5, store.visible().size)
        } finally { store.disconnect() }
    }

    // Optional manual launcher check, isolated from the APK and normal test runs.
    @Test fun launcherFixture() {
        val action = InstrumentationRegistry.getArguments().getString("fixture") ?: return
        when (action) {
            "seed" -> seed()
            "home" -> {
                seed()
                store.replace(store.session!!, listOf(
                    tasks[0].copy(icon = "✉️", date = day.minusDays(1)),
                    today.copy(icon = "🌱"), tasks[2],
                    tasks[3].copy(icon = "📦", date = day.plusDays(1)),
                    tasks[4].copy(icon = "📚", date = day.plusDays(3))
                ))
            }
            "night" -> {
                seed()
                store.prefs.edit().putBoolean("darkCards", true).commit()
            }
            "single" -> {
                if (store.account == null) seed()
                store.replace(store.session!!, listOf(today.copy(date = day.minusDays(1))))
            }
            "long" -> {
                seed()
                store.replace(store.session!!, List(58) {
                    today.copy(id = it.toString(), title = "Revisar a apresentação do próximo trimestre e enviar para o time", date = day.minusDays(15))
                })
            }
            "checkSecond" -> {
                assertEquals("Regar as plantas", store.pending.single().title)
                assertEquals(4, store.visible().size)
            }
            "checkHome" -> {
                assertEquals("Regar as plantas", store.pending.single().title)
                assertEquals(2, store.visible().size)
                assertEquals(4, store.allOpen().size)
            }
            "check" -> {
                assertEquals("Enviar a proposta", store.pending.single().title)
                assertEquals(4, store.visible().size)
            }
            "clear" -> {
                Sync.stop(context)
                store.disconnect()
            }
        }
        TodayWidget.render(context)
    }
}
