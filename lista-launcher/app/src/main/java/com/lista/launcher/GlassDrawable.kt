package com.lista.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Material de vidro no estilo do iOS: superfície lisa e translúcida, sem contorno, com só
 * um fio de luz no alto (como a luz pegando na borda de cima do vidro). O desfoque do que
 * está atrás vem do sistema (janela / RenderEffect) quando o aparelho permite.
 */
class GlassDrawable(
    context: Context,
    private val radiusDp: Float,
    /** Cor da superfície (com transparência). */
    private val fill: Int,
    /** Arredonda só os cantos de cima (painel que sobe de baixo). */
    private val topCornersOnly: Boolean = false,
    /** Intensidade do fio de luz no alto (0 = nenhum). */
    private val highlight: Float = 0.10f,
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.8f * density
    }
    private val path = Path()
    private var alphaMul = 255

    /** Clareia um pouco a superfície enquanto o dedo está em cima. */
    var glow = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            fillPaint.color = brighten(fill, 0.06f * field)
            invalidateSelf()
        }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        val r = radiusDp * density
        val inset = edgePaint.strokeWidth / 2f
        path.reset()
        path.addRoundRect(
            RectF(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset),
            if (topCornersOnly) floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) else FloatArray(8) { r },
            Path.Direction.CW,
        )
        // A luz só aparece no alto e some antes do meio dos lados.
        val fade = bounds.top + minOf(bounds.height() * 0.35f, r * 1.2f + 1f)
        edgePaint.shader = LinearGradient(
            0f, bounds.top.toFloat(), 0f, fade,
            intArrayOf(white(highlight), white(0f)),
            null, Shader.TileMode.CLAMP,
        )
    }

    private fun white(a: Float) = Color.argb((255 * a).toInt().coerceIn(0, 255), 255, 255, 255)

    private fun brighten(color: Int, amount: Float): Int {
        fun ch(c: Int) = (c + (255 - c) * amount).toInt().coerceIn(0, 255)
        val a = (Color.alpha(color) + 255 * amount).toInt().coerceIn(0, 255)
        return Color.argb(a, ch(Color.red(color)), ch(Color.green(color)), ch(Color.blue(color)))
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val save = if (alphaMul < 255) canvas.saveLayerAlpha(RectF(bounds), alphaMul) else -1
        canvas.drawPath(path, fillPaint)
        if (highlight > 0f) canvas.drawPath(path, edgePaint)
        if (save >= 0) canvas.restoreToCount(save)
    }

    override fun getOutline(outline: Outline) {
        val r = radiusDp * density
        if (topCornersOnly) {
            outline.setRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom + r.toInt(), r)
        } else {
            outline.setRoundRect(bounds, r)
        }
    }

    override fun setAlpha(alpha: Int) {
        alphaMul = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("API antiga do Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** Painéis escuros (menus, categoria aberta), como o material escuro do iOS. */
        const val PANEL = 0xEE1C1C20.toInt()

        /** Superfícies claras sobre o fundo (caixas, busca). */
        const val SURFACE = 0x17FFFFFF

        /** Botão sobre o papel de parede da tela inicial. */
        const val ON_WALLPAPER = 0x2EFFFFFF
    }
}
