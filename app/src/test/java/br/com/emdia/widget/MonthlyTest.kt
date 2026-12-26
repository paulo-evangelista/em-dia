package br.com.emdia.widget

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MonthlyTest {
    private val day = LocalDate.parse("2026-12-26")
    private val next = LocalDate.parse("2027-01-04")
    private val rule = Monthly("Pagar conta", 4)
    private val real = Todo("a", "b", "Pagar conta", next)

    @Test fun annualRolloverAndCompletion() {
        assertEquals(next, rule.next(day))
        assertEquals(next.plusMonths(1), rule.next(next))
        val completed = rule.copy(lastCompleted = next, icon = "📚", checked = day)
        assertEquals(next.plusMonths(1), completed.next(day))
        assertEquals(listOf(rule, completed), Monthly.decode(Monthly.encode(listOf(rule, completed))))
    }

    @Test fun skipDatesThatDoNotExist() {
        assertEquals(LocalDate.parse("2027-03-31"), rule.copy(day = 31).next(LocalDate.parse("2027-01-31")))
        assertEquals(LocalDate.parse("2028-02-29"), rule.copy(day = 29).next(LocalDate.parse("2028-02-01")))
    }

    @Test fun realWinsOnlyForMatchingTitleAndDay() {
        assertNull(rule.prediction(day, listOf(real.copy(title = " pagar CONTA "))))
        val others = listOf(real.copy(list = Store.DEMO_LIST), real.copy(title = "Conta"),
            real.copy(date = next.minusDays(1)), real.copy(date = next.minusMonths(1)))
        val forecast = rule.prediction(day, others)!!
        assertEquals(next, forecast.date)
        assertEquals(Monthly.PREVIEW, forecast.list)
        assertEquals("📌", forecast.emoji)
        assertThrows(IllegalArgumentException::class.java) {
            TasksApi { _, _, _ -> error("Unexpected request") }.complete(forecast)
        }
    }

    @Test fun historyReadOnlyLatestMatchingDate() {
        val history = TasksApi { path, body, _ ->
            assertNull(body)
            when {
                path.startsWith("users/") -> JSONObject("""{"items":[{"id":"a"}]}""")
                path.contains("pageToken=") -> JSONObject("""{"items":[
                    {"title":"Pagar conta","due":"2026-12-04","status":"completed"},
                    {"title":"Pagar conta","due":"2027-01-04","status":"needsAction"},
                    {"title":"Pagar conta","due":"2026-12-05","status":"completed"}]}""")
                else -> {
                    assertTrue(path.contains("showHidden=true"))
                    assertTrue(path.contains("completedMin=2026-09-26T00:00:00Z"))
                    JSONObject("""{"items":[{"title":"Pagar conta","due":"2026-11-04","status":"completed"}],"nextPageToken":"2"}""")
                }
            }
        }.recentMonthly(listOf(rule), day)
        assertEquals(mapOf(rule.id to next.minusMonths(1)), history)
    }

    @Test fun pendingCompletionCannotAffectNextOccurrence() {
        val api = TasksApi { _, body, _ ->
            assertNull(body)
            JSONObject("""{"status":"needsAction","due":"2027-02-04","etag":"next"}""")
        }
        assertFalse(api.complete(real))
    }
}
