package com.lista.launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream
import java.time.Duration

/**
 * Gera PNGs das telas para conferência visual (sem emulador).
 * Rodar: SCREENSHOT_DIR=/algum/dir ./gradlew testReleaseUnitTest -Pscreenshots
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xhdpi")
class ScreenshotTest {

    private val outDir = File(System.getenv("SCREENSHOT_DIR") ?: "build/screenshots").apply { mkdirs() }

    private val names = listOf(
        "99", "Agenda", "Amazon", "Banco do Brasil", "Bradesco", "Calculadora", "Câmera", "Chrome",
        "Configurações", "Contatos", "Drive", "Duolingo", "Fotos", "Gmail", "Google", "Google Maps",
        "iFood", "Instagram", "Itaú", "Kindle", "LinkedIn", "Mensagens", "Mercado Livre", "Netflix",
        "Notas", "Nubank", "Picpay", "Pinterest", "Play Store", "Relógio", "Shopee", "Spotify",
        "Telefone", "Telegram", "TikTok", "Uber", "Waze", "WhatsApp", "X", "YouTube", "YouTube Music",
    )

    private fun key(name: String) = "pkg.${name.hashCode().toUInt()}/.Main#0"

    private val recentlyInstalled = setOf("Duolingo", "Shopee", "Picpay", "Kindle")

    private fun fakeApps() = names.map { n ->
        val pkg = if (n == "WhatsApp") "com.whatsapp" else "pkg.${n.hashCode().toUInt()}"
        val installed = if (n in recentlyInstalled) System.currentTimeMillis() - 2L * 24 * 3600 * 1000 else 0L
        RawApp(
            key(n), ComponentName(pkg, ".Main"), Process.myUserHandle(), n,
            isMainProfile = true, isSystem = false, installTime = installed,
        )
    }

    private fun idle(ms: Long = 600) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun start(favorites: List<String>, blocks: Boolean = false, sideways: Boolean = false): Activity {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("lista", Context.MODE_PRIVATE).edit()
            .putString("favorites", favorites.joinToString("\n") { key(it) })
            .putBoolean("initialized", true)
            .putBoolean("drawer_blocks", blocks)
            .putBoolean("open_sideways", sideways)
            .commit()
        MainActivity.testApps = fakeApps()
        MainActivity.testIcons = { raw -> FakeIcon(raw.label) }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.findViewById<View>(R.id.defaultBanner).visibility = View.GONE
        // Os ícones são desenhados numa thread separada.
        Thread.sleep(300)
        idle()
        return activity
    }

    @After fun reset() {
        MainActivity.testApps = null
        MainActivity.testIcons = null
        MainActivity.testWidgetFactory = null
    }

    /** Ícone de mentira: quadrado arredondado colorido com a inicial do app. */
    private class FakeIcon(private val label: String) : android.graphics.drawable.Drawable() {
        private val palette = intArrayOf(
            0xFF2E7D32.toInt(), 0xFF1565C0.toInt(), 0xFFC62828.toInt(), 0xFF6A1B9A.toInt(),
            0xFFEF6C00.toInt(), 0xFF00838F.toInt(), 0xFF37474F.toInt(), 0xFFAD1457.toInt(),
        )
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette[(label.hashCode() and 0x7fffffff) % palette.size] }
        private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val r = b.width() * 0.3f
            canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, bg)
            fg.textSize = b.height() * 0.5f
            val y = b.exactCenterY() - (fg.descent() + fg.ascent()) / 2f
            canvas.drawText(label.take(1).uppercase(), b.exactCenterX(), y, fg)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
        @Deprecated("API antiga do Drawable")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun wallpaper(c: Canvas, w: Int, h: Int, light: Boolean) {
        // Prévia local com uma imagem qualquer como papel de parede (não vai para o repositório).
        val file = System.getenv("SCREENSHOT_WALLPAPER")
        if (!light && file != null && File(file).exists()) {
            val src = android.graphics.BitmapFactory.decodeFile(file)
            val crop = System.getenv("SCREENSHOT_WALLPAPER_CROP")?.split(',')?.map { it.trim().toInt() }
            val r = if (crop != null && crop.size == 4) android.graphics.Rect(crop[0], crop[1], crop[2], crop[3])
            else android.graphics.Rect(0, 0, src.width, src.height)
            // Recorte central na proporção da tela.
            val scale = maxOf(w.toFloat() / r.width(), h.toFloat() / r.height())
            val cw = (w / scale).toInt()
            val ch = (h / scale).toInt()
            val cx = r.centerX()
            val cy = r.centerY()
            val srcRect = android.graphics.Rect(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2)
            c.drawBitmap(src, srcRect, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            return
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (light) {
            p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(236, 226, 208), Color.rgb(170, 196, 214), Shader.TileMode.CLAMP)
        } else {
            p.shader = LinearGradient(0f, 0f, w * 0.3f, h.toFloat(), Color.rgb(28, 44, 66), Color.rgb(12, 14, 26), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        val blobs = if (light) {
            listOf(Triple(0.8f, 0.25f, Color.argb(160, 255, 190, 150)), Triple(0.15f, 0.7f, Color.argb(140, 140, 180, 255)))
        } else {
            listOf(Triple(0.85f, 0.3f, Color.argb(150, 70, 110, 170)), Triple(0.1f, 0.75f, Color.argb(120, 150, 80, 120)))
        }
        for ((x, y, color) in blobs) {
            p.shader = RadialGradient(w * x, h * y, w * 0.7f, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        }
    }

    private fun capture(activity: Activity, name: String, light: Boolean = false, withDialog: Boolean = false) {
        idle()
        val decor = activity.window.decorView
        val bmp = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // Animações de view só começam no primeiro desenho: desenha, avança o relógio, desenha de novo.
        decor.draw(c)
        idle(900)
        c.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        wallpaper(c, decor.width, decor.height, light)
        decor.draw(c)
        if (withDialog) {
            val dialogDecor = ShadowDialog.getLatestDialog().window!!.decorView
            c.drawColor(Color.argb(140, 0, 0, 0))
            c.save()
            c.translate(0f, (decor.height - dialogDecor.height).toFloat())
            dialogDecor.draw(c)
            c.restore()
        }
        FileOutputStream(File(outDir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun touch(activity: Activity, action: Int, x: Float, y: Float, down: Long) {
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        activity.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun call(activity: Activity, method: String, vararg args: Any) {
        val m = MainActivity::class.java.declaredMethods.first { it.name == method && it.parameterCount == args.size }
        m.isAccessible = true
        m.invoke(activity, *args)
    }

    /**
     * A animação de entrada das linhas usa o relógio de quadros da janela, que não anda
     * quando a captura chama draw() manualmente; aqui só pulamos para o estado final.
     */
    private fun finishRowAnimation(activity: Activity) {
        val list = activity.findViewById<android.widget.ListView>(R.id.appList)
        list.layoutAnimation = null
        for (i in 0 until list.childCount) list.getChildAt(i).clearAnimation()
    }

    @Test fun telas() {
        val favorites = listOf("Telefone", "WhatsApp", "Câmera", "Chrome", "Spotify", "Nubank")
        val a = start(favorites)
        capture(a, "1-home.png")
        capture(a, "2-home-claro.png", light = true)

        // Arrastar na borda direita da tela inicial: abre a lista e rola junto com o dedo.
        val decor = a.window.decorView
        val x = decor.width - 12f
        val t0 = SystemClock.uptimeMillis()
        touch(a, MotionEvent.ACTION_DOWN, x, decor.height * 0.40f, t0)
        idle(50)
        for (i in 1..10) {
            touch(a, MotionEvent.ACTION_MOVE, x, decor.height * (0.40f + 0.018f * i), t0)
            idle(16)
        }
        idle(300)
        capture(a, "3-borda-rolando.png")
        touch(a, MotionEvent.ACTION_UP, x, decor.height * 0.58f, t0)
        idle(400)
        capture(a, "4-lista-apos-soltar.png")

        // Lista aberta pelo topo.
        call(a, "closeDrawer", false)
        idle()
        val animated = MainActivity::class.java.declaredClasses.first { it.simpleName == "OpenMode" }
            .enumConstants!!.first { it.toString() == "ANIMATED" }
        call(a, "openDrawer", animated)
        idle(1000)
        finishRowAnimation(a)
        capture(a, "5-lista.png")

        a.findViewById<EditText>(R.id.search).setText("go")
        capture(a, "6-busca.png")
        a.findViewById<EditText>(R.id.search).setText("")

        // Menu de um app (painel inferior).
        val entry = MainActivity::class.java.getDeclaredField("allApps").let {
            it.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            (it.get(a) as List<AppEntry>).first { app -> app.label == "Spotify" }
        }
        call(a, "showAppMenu", entry)
        capture(a, "7-menu-app.png", withDialog = true)
        ShadowDialog.getLatestDialog().dismiss()

        call(a, "closeDrawer", false)
        call(a, "showSettings")
        capture(a, "8-opcoes.png", withDialog = true)
    }

    @Test fun arrastarNaTela() {
        val a = start(listOf("Telefone", "WhatsApp", "Câmera", "Chrome"))
        val decor = a.window.decorView
        val h = decor.height.toFloat()
        val x = decor.width * 0.5f
        val drawer = a.findViewById<View>(R.id.drawer)
        val list = a.findViewById<android.widget.ListView>(R.id.appList)

        // Arrastar para cima no meio da tela (área vazia): a lista abre e segue o dedo.
        var t = SystemClock.uptimeMillis()
        touch(a, MotionEvent.ACTION_DOWN, x, h * 0.45f, t)
        for (i in 1..12) {
            idle(16)
            touch(a, MotionEvent.ACTION_MOVE, x, h * (0.45f - 0.025f * i), t)
        }
        idle(16)
        assertEquals(View.VISIBLE, drawer.visibility)
        assertTrue("a lista deveria ter rolado", list.firstVisiblePosition >= 3)
        capture(a, "9-arrastando-na-tela.png")
        // E descer de novo, ainda com o dedo na tela, volta a lista.
        for (i in 1..12) {
            idle(16)
            touch(a, MotionEvent.ACTION_MOVE, x, h * (0.15f + 0.025f * i), t)
        }
        idle(16)
        assertEquals(0, list.firstVisiblePosition)
        touch(a, MotionEvent.ACTION_UP, x, h * 0.45f, t)
        idle(600)

        // Arrastar para baixo: abre a lista com o campo de busca focado (teclado).
        call(a, "closeDrawer", false)
        idle()
        t = SystemClock.uptimeMillis()
        touch(a, MotionEvent.ACTION_DOWN, x, h * 0.35f, t)
        for (i in 1..6) {
            idle(16)
            touch(a, MotionEvent.ACTION_MOVE, x, h * (0.35f + 0.02f * i), t)
        }
        touch(a, MotionEvent.ACTION_UP, x, h * 0.47f, t)
        idle(600)
        assertEquals(View.VISIBLE, drawer.visibility)
        assertTrue("a busca deveria estar focada", a.findViewById<EditText>(R.id.search).hasFocus())
        finishRowAnimation(a)
        capture(a, "10-deslizar-para-baixo.png")

        // Deslizar para cima a partir da faixa de baixo: painel "Recentes" (histórico do Lista).
        call(a, "closeDrawer", false)
        idle()
        assertEquals(View.INVISIBLE, drawer.visibility)
        val now = System.currentTimeMillis()
        RuntimeEnvironment.getApplication().getSharedPreferences("lista", Context.MODE_PRIVATE).edit()
            .putString(
                "launch_history",
                listOf("WhatsApp" to 1L, "Spotify" to 14L, "Nubank" to 190L, "Chrome" to 1600L)
                    .joinToString("\n") { "${key(it.first)}|${now - it.second * 60_000}" },
            ).commit()
        val zone = a.findViewById<View>(R.id.bottomZone)
        val loc = IntArray(2)
        zone.getLocationOnScreen(loc)
        val y0 = loc[1] + zone.height / 2f
        t = SystemClock.uptimeMillis()
        touch(a, MotionEvent.ACTION_DOWN, x, y0, t)
        for (i in 1..6) {
            idle(16)
            touch(a, MotionEvent.ACTION_MOVE, x, y0 - 30f * i, t)
        }
        touch(a, MotionEvent.ACTION_UP, x, y0 - 180f, t)
        repeat(40) {
            if (ShadowDialog.getLatestDialog()?.isShowing == true) return@repeat
            Thread.sleep(25)
            idle(25)
        }
        assertEquals("a lista não deveria abrir", View.INVISIBLE, drawer.visibility)
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue("deveria mostrar os recentes", dialog?.isShowing == true)
        assertEquals("Recentes", dialog!!.findViewById<android.widget.TextView>(R.id.sheetTitle).text.toString())
        capture(a, "11-recentes.png", withDialog = true)
    }

    /** Barra de pesquisa de mentira, só para ver o encaixe do widget na tela. */
    private fun fakeSearchBar(ctx: Context): View {
        val bar = android.widget.TextView(ctx).apply {
            text = "G      Pesquisar"
            textSize = 16f
            setTextColor(Color.rgb(60, 64, 67))
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(48, 0, 48, 0)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(235, 255, 255, 255))
                cornerRadius = 200f
            }
        }
        return android.widget.FrameLayout(ctx).apply {
            setPadding(24, 12, 24, 12)
            addView(bar, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
    }

    @Test fun widget() {
        RuntimeEnvironment.getApplication().getSharedPreferences("lista", Context.MODE_PRIVATE).edit()
            .putString("widgets", "7:0").commit()
        MainActivity.testWidgetFactory = { _ -> fakeSearchBar(RuntimeEnvironment.getApplication()) }
        val a = start(listOf("Telefone", "WhatsApp", "Câmera", "Chrome"))
        val widgets = a.findViewById<android.widget.LinearLayout>(R.id.widgets)
        assertEquals("o widget salvo deveria voltar ao abrir", 1, widgets.childCount)
        capture(a, "12-widget.png")

        // Tocar e segurar no widget: menu do widget.
        val frame = widgets.getChildAt(0)
        val loc = IntArray(2)
        frame.getLocationOnScreen(loc)
        val x = loc[0] + frame.width / 2f
        val y = loc[1] + frame.height / 2f
        val t = SystemClock.uptimeMillis()
        touch(a, MotionEvent.ACTION_DOWN, x, y, t)
        idle(800)
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue("toque longo deveria abrir o menu do widget", dialog?.isShowing == true)
        touch(a, MotionEvent.ACTION_UP, x, y, t)
        capture(a, "13-menu-widget.png", withDialog = true)

        // Remover pelo menu.
        val items = dialog!!.findViewById<android.widget.LinearLayout>(R.id.sheetItems)
        items.getChildAt(items.childCount - 1).performClick()
        idle()
        assertEquals(0, widgets.childCount)
        assertEquals("", RuntimeEnvironment.getApplication().getSharedPreferences("lista", Context.MODE_PRIVATE).getString("widgets", ""))
    }

    @Test fun biblioteca() {
        val now = System.currentTimeMillis()
        RuntimeEnvironment.getApplication().getSharedPreferences("lista", Context.MODE_PRIVATE).edit()
            .putString(
                "launch_history",
                listOf("WhatsApp" to 1L, "Spotify" to 14L, "Nubank" to 190L, "Chrome" to 400L, "Instagram" to 900L)
                    .joinToString("\n") { "${key(it.first)}|${now - it.second * 60_000}" },
            ).commit()
        val a = start(listOf("Telefone", "WhatsApp", "Câmera", "Chrome"), blocks = true, sideways = true)
        val decor = a.window.decorView
        val w = decor.width.toFloat()
        val h = decor.height.toFloat()
        val drawer = a.findViewById<View>(R.id.drawer)
        val library = a.findViewById<LibraryView>(R.id.library)

        // Deslizar para a esquerda: a gaveta entra pela direita seguindo o dedo.
        var t = SystemClock.uptimeMillis()
        touch(a, MotionEvent.ACTION_DOWN, w * 0.85f, h * 0.5f, t)
        for (i in 1..8) {
            idle(16)
            touch(a, MotionEvent.ACTION_MOVE, w * (0.85f - 0.05f * i), h * 0.5f, t)
        }
        idle(16)
        assertEquals(View.VISIBLE, drawer.visibility)
        assertTrue("a gaveta deveria estar no meio do caminho", drawer.translationX > 0f && drawer.translationX < w)
        capture(a, "14-deslizando-para-o-lado.png")
        touch(a, MotionEvent.ACTION_UP, w * 0.45f, h * 0.5f, t)
        idle(800)
        assertEquals(0f, drawer.translationX, 0.5f)
        assertEquals(View.VISIBLE, library.visibility)
        capture(a, "15-biblioteca.png")

        // Bloquinho de 4 ícones: abre a categoria inteira.
        val cluster = library.findViewWithTag<View>("cluster:Social")
        assertTrue("Social deveria ter mais de 4 apps", cluster != null)
        cluster.performClick()
        idle(400)
        assertEquals(View.VISIBLE, a.findViewById<View>(R.id.folder).visibility)
        capture(a, "16-categoria.png")
        call(a, "onDrawerBack")
        idle(400)
        assertEquals(View.GONE, a.findViewById<View>(R.id.folder).visibility)

        // Tocar na busca mostra a lista de A a Z.
        a.findViewById<EditText>(R.id.search).requestFocus()
        idle()
        assertEquals(View.GONE, library.visibility)
        a.findViewById<EditText>(R.id.search).clearFocus()
        idle()
        assertEquals(View.VISIBLE, library.visibility)

        // Deslizar para a direita: volta para a tela inicial.
        t = SystemClock.uptimeMillis()
        touch(a, MotionEvent.ACTION_DOWN, w * 0.2f, h * 0.6f, t)
        for (i in 1..8) {
            idle(16)
            touch(a, MotionEvent.ACTION_MOVE, w * (0.2f + 0.08f * i), h * 0.6f, t)
        }
        touch(a, MotionEvent.ACTION_UP, w * 0.84f, h * 0.6f, t)
        idle(800)
        assertEquals(View.INVISIBLE, drawer.visibility)
        assertEquals(0f, a.findViewById<View>(R.id.homeLayer).translationX, 0.5f)
    }
}
