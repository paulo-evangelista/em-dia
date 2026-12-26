package br.com.emdia.widget

import android.content.Context
import android.graphics.*
import android.view.View

/** A sample home screen, used only on the settings page. */
class Wallpaper(context: Context) : View(context) {
    var light = false
        set(value) {
            field = value
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val colors = if (light) intArrayOf(0xffb8dbff.toInt(), 0xfffdf0d5.toInt())
            else intArrayOf(0xff232366.toInt(), 0xff6266cd.toInt(), 0xfff6ac91.toInt())
        paint.shader = LinearGradient(0f, 0f, 0f, h * .93f, colors, null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.color = if (light) 0xfffffaf0.toInt() else 0xffffe9c9.toInt()
        canvas.drawCircle(w * .805f, h * .29f, h * .092f, paint)
        canvas.scale(w / 360f, h / 190f)
        paint.color = if (light) 0xffb1cee2.toInt() else 0xff5656a8.toInt()
        canvas.drawPath(Path().apply {
            moveTo(0f, 149f)
            cubicTo(96f, 172f, 148f, 106f, 214f, 113f)
            cubicTo(278f, 122f, 324f, 62f, 360f, 72f)
            lineTo(360f, 190f)
            lineTo(0f, 190f)
            close()
        }, paint)
        paint.color = if (light) 0xff93bacd.toInt() else 0xff363779.toInt()
        canvas.drawPath(Path().apply {
            moveTo(0f, 109f)
            cubicTo(84f, 94f, 92f, 137f, 211f, 151f)
            cubicTo(311f, 166f, 294f, 105f, 360f, 111f)
            lineTo(360f,190f)
            lineTo(0f,190f)
            close()
        }, paint)
        paint.color = if (light) 0xff789db6.toInt() else 0xff202659.toInt()
        canvas.drawPath(Path().apply {
            moveTo(0f,165f)
            cubicTo(84f,186f, 185f,165f, 255f,145f)
            cubicTo(302f,131f, 311f,147f, 360f,131f)
            lineTo(360f,190f)
            lineTo(0f,190f)
            close()
        }, paint)
    }
}
