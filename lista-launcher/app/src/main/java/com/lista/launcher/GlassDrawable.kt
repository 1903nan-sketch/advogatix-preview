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
 * Material de vidro ("Liquid Glass"): preenchimento translúcido levemente mais claro no
 * alto, um reflexo suave no terço de cima e uma borda que brilha mais no canto superior
 * esquerdo e no inferior direito, como luz batendo na borda de um vidro.
 *
 * O desfoque do que está atrás vem do sistema (janela / RenderEffect); este desenho cuida
 * só do vidro em si.
 */
class GlassDrawable(
    context: Context,
    private val radiusDp: Float,
    /** Cor base do vidro (com transparência). */
    private val tint: Int = 0x1FFFFFFF,
    /** Arredonda só os cantos de cima (painel que sobe de baixo). */
    private val topCornersOnly: Boolean = false,
    /** Intensidade do brilho da borda e do reflexo (0..1). */
    private val shine: Float = 1f,
) : Drawable() {

    private val density = context.resources.displayMetrics.density
    private val stroke = 1f * density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
    }
    private val path = Path()
    private val sheenPath = Path()
    private var alphaMul = 255

    /** Brilho extra (ex.: enquanto o dedo está em cima). */
    var glow = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            rebuildShaders()
            invalidateSelf()
        }

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        super.onBoundsChange(bounds)
        rebuildPaths()
        rebuildShaders()
    }

    private fun radii(r: Float): FloatArray =
        if (topCornersOnly) floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) else FloatArray(8) { r }

    private fun rebuildPaths() {
        val b = bounds
        val r = radiusDp * density
        val half = stroke / 2f
        path.reset()
        path.addRoundRect(
            RectF(b.left + half, b.top + half, b.right - half, b.bottom - half),
            radii(r),
            Path.Direction.CW,
        )
        // Reflexo: faixa de cima do vidro.
        sheenPath.reset()
        sheenPath.addRoundRect(
            RectF(b.left + half, b.top + half, b.right - half, b.top + b.height() * 0.5f),
            floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f),
            Path.Direction.CW,
        )
    }

    private fun white(a: Float) = Color.argb((255 * a).toInt().coerceIn(0, 255), 255, 255, 255)

    private fun rebuildShaders() {
        val b = bounds
        if (b.isEmpty) return
        val k = (shine + glow * 0.6f).coerceAtMost(1.6f)
        // Vidro um pouco mais claro em cima.
        fill.shader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
            intArrayOf(lighten(tint, 0.05f * k), tint),
            null, Shader.TileMode.CLAMP,
        )
        sheen.shader = LinearGradient(
            0f, b.top.toFloat(), 0f, b.top + b.height() * 0.5f,
            intArrayOf(white(0.07f * k), white(0f)),
            null, Shader.TileMode.CLAMP,
        )
        // Borda: brilho forte no canto de cima à esquerda, some no meio, volta fraco embaixo à direita.
        rim.shader = LinearGradient(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            intArrayOf(white(0.55f * k), white(0.10f * k), white(0.04f), white(0.22f * k)),
            floatArrayOf(0f, 0.35f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun lighten(color: Int, amount: Float): Int {
        val a = Color.alpha(color) + (255 * amount).toInt()
        return Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val save = if (alphaMul < 255) canvas.saveLayerAlpha(RectF(bounds), alphaMul) else -1
        canvas.drawPath(path, fill)
        canvas.drawPath(sheenPath, sheen)
        canvas.drawPath(path, rim)
        if (save >= 0) canvas.restoreToCount(save)
    }

    override fun getOutline(outline: Outline) {
        val r = radiusDp * density
        if (topCornersOnly) {
            // Estende para baixo para só os cantos de cima ficarem arredondados.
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
        /** Tom dos painéis escuros (menus, categoria aberta) quando há desfoque atrás. */
        const val PANEL_TINT_BLUR = 0xD9141418.toInt()

        /** Sem desfoque disponível, o painel precisa ser mais opaco para ler bem. */
        const val PANEL_TINT_SOLID = 0xF2161619.toInt()
    }
}
