package br.com.emdia.widget

import android.view.View
import android.widget.ImageView
import android.widget.TextView
import java.time.LocalDate

data class CardStyle(val dark: Boolean, val late: Boolean) {
    val paper = if (dark) R.drawable.night else R.drawable.paper
    val check = if (dark) R.drawable.check_dark else R.drawable.check
    val ink = if (dark) 0xfffafaff.toInt() else 0xff1d2032.toInt()
    val muted = if (dark) 0xffc4c7dc.toInt() else 0xff66697b.toInt()
    val badge = when {
        late && dark -> R.drawable.late_dark
        late -> R.drawable.late
        dark -> R.drawable.today_dark
        else -> R.drawable.today
    }
    val dateColor = when {
        late && dark -> 0xffffb6b6.toInt()
        late -> 0xffb22532.toInt()
        dark -> 0xffa3efc6.toInt()
        else -> 0xff146a41.toInt()
    }
}

fun View.showCard(todo: Todo, index: Int, total: Int, dark: Boolean) {
    val day = LocalDate.now()
    val style = CardStyle(dark, todo.date < day)
    findViewById<View>(R.id.card).setBackgroundResource(style.paper)
    findViewById<ImageView>(R.id.circle).setImageResource(style.check)
    findViewById<TextView>(R.id.emoji).text = todo.emoji
    findViewById<TextView>(R.id.title).apply {
        text = todo.title
        setTextColor(style.ink)
    }
    findViewById<TextView>(R.id.due).apply {
        text = todo.whenDue(day)
        setBackgroundResource(style.badge)
        setTextColor(style.dateColor)
    }
    findViewById<TextView>(R.id.count).apply {
        text = "${index + 1} de $total"
        setTextColor(style.muted)
    }
}
