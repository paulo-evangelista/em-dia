package br.com.emdia.widget

import java.time.LocalDate
import java.time.temporal.ChronoUnit

fun Todo.whenDue(today: LocalDate): String = when (val days = ChronoUnit.DAYS.between(date, today)) {
    0L -> "Hoje"
    1L -> "Ontem"
    -1L -> "Amanhã"
    else -> if (days > 0) "$days dias atrás" else date.format(java.time.format.DateTimeFormatter.ofPattern(
        if (date.year == today.year) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy", java.util.Locale.forLanguageTag("pt-BR")))
}

object Emojis {
    const val FALLBACK = "📌"

    // A whole, separate line is reserved for the marker. Never rewrite existing text.
    private val line = Regex("""(?m)^emdia:\[([^\r\n\]]{1,96})\][ \t]*$""")
    private val hex = Regex("""[0-9a-fA-F]{4,6}(-[0-9a-fA-F]{4,6}){0,14}""")
    fun read(notes: String): String? {
        val value = line.findAll(notes).lastOrNull()?.groupValues?.get(1) ?: return null
        val points = if (hex.matches(value)) value.split("-").map { it.toInt(16) }
            else value.codePoints().toArray().toList()
        if (points.isEmpty() || points.size > 15) return null
        val keycap = points.last() == 0x20E3
        if (points.any {
            it !in 0x1F000..0x1FAFF && it !in 0x2190..0x2BFF &&
                it !in 0xE0020..0xE007F && it !in setOf(0xFE0F, 0x200D, 0xA9, 0xAE, 0x203C,
                    0x2049, 0x2122, 0x2139, 0x3030, 0x303D, 0x3297, 0x3299) &&
                !(keycap && (it == 0x20E3 || it == 35 || it == 42 || it in 48..57))
        } || points.first() == 0xFE0F || points.first() == 0x200D) return null
        return buildString { points.forEach { appendCodePoint(it) } }
    }

    fun marker(emoji: String): String {
        val code = emoji.codePoints().toArray().joinToString("-") {
            it.toString(16).uppercase().padStart(4, '0')
        }
        return "emdia:[$code]"
    }

    fun withChoice(notes: String, emoji: String): String? {
        val matches = line.findAll(notes).toList()
        if (matches.isEmpty()) return append(notes, emoji)
        // A malformed or ambiguous marker may be user-authored prose.
        if (matches.size != 1 || read(notes) == null) return null
        val range = matches.single().groups[1]!!.range
        return notes.replaceRange(range, marker(emoji).substringAfter('[').dropLast(1))
            .takeIf { it.length <= 8192 }
    }

    fun append(notes: String, emoji: String): String? {
        if ("emdia:[" in notes) return null
        val separator = if (notes.isEmpty() || notes.endsWith('\n')) "" else "\n"
        return "$notes${separator}${marker(emoji)}".takeIf { it.length <= 8192 }
    }
}
