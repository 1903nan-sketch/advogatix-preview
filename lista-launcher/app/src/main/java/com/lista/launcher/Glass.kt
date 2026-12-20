package com.lista.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/** Utilidades do visual "Liquid Glass". */
object Glass {

    /**
     * O desfoque de verdade (do que está atrás da janela) existe a partir do Android 12, e o
     * próprio sistema pode desligá-lo (ex.: economia de bateria). Também respeita a opção do Lista.
     */
    fun blurAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31 || !Prefs(context).glassBlur) return false
        return try {
            context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Toque "gelatina": encolhe um pouco ao apertar e volta com um leve quique ao soltar;
     * o vidro brilha enquanto o dedo está em cima. Não consome o toque (o clique continua valendo).
     */
    @SuppressLint("ClickableViewAccessibility")
    fun liquidPress(view: View, pressedScale: Float = 0.92f) {
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(pressedScale).scaleY(pressedScale)
                        .setInterpolator(DecelerateInterpolator()).setDuration(110).start()
                    (v.background as? GlassDrawable)?.glow = 1f
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f)
                        .setInterpolator(OvershootInterpolator(3.2f)).setDuration(420).start()
                    (v.background as? GlassDrawable)?.glow = 0f
                }
            }
            false
        }
    }
}
