package br.com.emdia.widget

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CardsTest {
    private val today = LocalDate.of(2026, 12, 26)
    private val task = Todo("list", "id", "Regar as plantas", today)

    @Test fun calendarLabels() {
        assertEquals("Hoje", task.whenDue(today))
        assertEquals("Ontem", task.whenDue(today.plusDays(1)))
        assertEquals("2 dias atrás", task.whenDue(today.plusDays(2)))
        assertEquals("10 dias atrás", task.whenDue(today.plusDays(10)))
    }

    @Test fun noLossOrDuplication() {
        for (notes in listOf("", "  espaços  ", "A\n\nB\r\n", "Café ☕\nhttps://example.com")) {
            val updated = Emojis.append(notes, "🌱")!!
            assertTrue(updated.startsWith(notes))
            assertTrue(updated.endsWith("emdia:[1F331]"))
            assertEquals("🌱", Emojis.read(updated))
            assertNull(Emojis.append(updated, "💳"))
        }
        assertNull(Emojis.append("a".repeat(8192), "☕"))
        assertNull(Emojis.append("emdia:[codigo-externo]", "🌱"))
        assertEquals("✉️", Emojis.read(Emojis.append("Texto", "✉️")!!))
        assertEquals("☕", Emojis.read("Nota\nemdia:[☕]"))
        assertNull(Emojis.read("emdia:[FFFFFF]"))
    }

    @Test fun oldCacheAndNewCache() {
        assertEquals(task, decode("""[["list","id","Regar as plantas","2026-12-26"]]""").single())
        val pinned = task.copy(icon = "🍎")
        assertEquals("🍎", decode(listOf(pinned).encode()).single().emoji)
        assertEquals("📌", task.emoji)
        assertEquals("📌", task.copy(title = "Comprar café").emoji)
    }

    private fun record() = JSONObject().put("id", task.id).put("title", task.title)
        .put("status", "needsAction").put("due", today.toString()).put("etag", "\"version1\"")

    private fun fake(items: List<JSONObject>, patch: (JSONObject, String?) -> JSONObject) =
        TasksApi { path, body, version ->
            when {
                body != null -> patch(body, version)
                path.startsWith("users/") -> JSONObject("""{"items":[{"id":"list"}]}""")
                else -> JSONObject().put("items", JSONArray(items))
            }
        }

    @Test fun twoDevicesShareAnIconWithoutRewritingTheDescription() {
        val item = record().put("notes", "Preservar este texto.  \n")
        var writes = 0
        val api = fake(listOf(item)) { body, version ->
            writes++
            assertEquals("\"version1\"", version)
            assertEquals(1, body.length())
            assertEquals("Preservar este texto.  \nemdia:[1F331]", body.getString("notes"))
            item.put("notes", body.getString("notes"))
        }
        assertEquals("🌱", api.load(mapOf(task.key to "🌱")) { true }.single().icon)
        item.put("title", "Pagar a fatura")
        assertEquals("🌱", api.load(mapOf(task.key to "🌱")) { true }.single().icon)
        assertEquals(1, writes)
    }

    @Test fun concurrentEditIsNeverRetriedWithAnOldDescription() {
        val item = record().put("notes", "Antes")
        var writes = 0
        val api = fake(listOf(item)) { _, _ ->
            writes++
            item.put("notes", "Alterado no celular\nemdia:[1F4DA]")
            throw HttpError(412, "conditionNotMet")
        }
        assertEquals("📌", api.load(mapOf(task.key to "🌱")) { true }.single().emoji)
        assertEquals("📚", api.load().single().emoji)
        assertEquals("Alterado no celular\nemdia:[1F4DA]", item.getString("notes"))
        assertEquals(1, writes)
    }

    @Test fun skipMissingVersionsReadOnlyNotesAndLongNotes() {
        val missing = record().apply { remove("etag") }
        val items = listOf(missing, record().put("id","2").put("notes","emdia:[unknown]"),
            record().put("id","3").put("assignmentInfo",JSONObject()),
            record().put("id","4").put("notes","a".repeat(8192)))
        val api = fake(items) { _, _ -> error("Should not patch") }
        assertEquals(4, api.load(items.associate { "list/" + it.getString("id") to "🌱" }) { true }.size)
    }

    @Test fun noWriteWithoutChoiceAndFutureTaskCanBeTagged() {
        val note = "Descrição original  \r\nemdia:[1F331]  \r\nOutra linha"
        val item = record().put("due", today.plusDays(2).toString())
        var writes = 0
        val api = fake(listOf(item)) { patch, version ->
            assertEquals("\"version1\"", version)
            writes++
            assertEquals(1, patch.length())
            assertEquals(note.replace("1F331","1F4DA"), patch.getString("notes"))
            patch
        }
        assertEquals("📌", api.load { true }.single().emoji)
        assertEquals(0, writes)
        item.put("notes", note)
        assertEquals("📚", api.load(mapOf(task.key to "📚")) { true }.single().emoji)
        assertEquals(1, writes)
    }

    @Test fun compoundAndKeyboardEmojiRoundTrip() {
        for (emoji in listOf("🏳️‍🌈", "👩🏽‍💻", "1️⃣", "🇧🇷", "☀️", "📌", "❤️")) {
            assertEquals(emoji, Emojis.read(Emojis.marker(emoji)))
        }
        assertNull(Emojis.withChoice("emdia:[1F331]\nemdia:[1F331]", "☕"))
    }
}
