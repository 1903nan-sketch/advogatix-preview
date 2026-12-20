package com.lista.launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.app.AppOpsManager
import android.app.SearchManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.SizeF
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.AnimationUtils
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.HapticFeedbackConstants
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.LayoutAnimationController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var repo: AppRepository
    private lateinit var launcherApps: LauncherApps
    private lateinit var imm: InputMethodManager
    private lateinit var sheet: Sheet
    private lateinit var icons: IconCache
    private lateinit var widgetManager: AppWidgetManager
    private lateinit var widgetHost: AppWidgetHost
    private lateinit var widgetsView: LinearLayout
    /** Widget no meio da adição (esperando permissão ou configuração). */
    private var pendingWidgetId = -1

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rawApps: List<RawApp> = emptyList()
    private var allApps: List<AppEntry> = emptyList()
    private var drawerApps: List<AppEntry> = emptyList()
    private var byKey: Map<String, AppEntry> = emptyMap()
    private var sections: List<Pair<Char, Int>> = emptyList()

    // Views
    private lateinit var root: FrameLayout
    private lateinit var homeLayer: FrameLayout
    private lateinit var home: LinearLayout
    private lateinit var homeEdge: View
    private lateinit var edgePill: View
    private lateinit var bottomZone: View
    private lateinit var favoritesView: LinearLayout
    private lateinit var homeEmpty: TextView
    private lateinit var defaultBanner: TextView
    private lateinit var drawer: LinearLayout
    private lateinit var listFrame: FrameLayout
    private lateinit var search: EditText
    private lateinit var clearSearch: ImageView
    private lateinit var appList: ListView
    private lateinit var webSearch: TextView
    private lateinit var scrubber: AlphabetScrubber
    private lateinit var letterBubble: TextView
    private lateinit var adapter: AppListAdapter
    private lateinit var rowsIn: LayoutAnimationController
    private lateinit var library: LibraryView
    private lateinit var folder: FrameLayout
    private lateinit var folderPanel: View
    private lateinit var folderTitle: TextView
    private lateinit var folderGrid: LinearLayout

    /** Gaveta em caixas (estilo iPhone) ou em lista; abrir para o lado ou para cima. */
    private var blocksStyle = true
    private var openSideways = true

    /** 0 = tela inicial, 1 = gaveta (quando a troca é para o lado, como páginas). */
    private var sideProgress = 0f
    private var sideAnimator: ValueAnimator? = null
    private var sideStartX = 0f
    private var sideStartProgress = 0f
    private var openedSideways = false

    // Liquid Glass: desfoque do papel de parede atrás da gaveta (Android 12+).
    private lateinit var homeSearch: View
    private var blurSupported = false
    private var backdropRadius = -1
    private var backdropLevel = 0f
    private var folderBlur: ValueAnimator? = null
    private var blurListener: Any? = null

    /** Último uso de cada pacote ("Acesso aos dados de uso"), para as Sugestões. */
    private var usageTimes: Map<String, Long> = emptyMap()
    private var librarySignature = ""

    private var drawerOpen = false
    private var imeVisible = false
    private var backCallback: Any? = null
    private var edgeEnabled = true
    private var iconStyle = IconCache.Style.COLOR

    private lateinit var gestures: GestureDetector
    private var downListAtTop = false
    private var downOnScrubber = false
    /** Toque que começou na borda direita da tela inicial e está rolando a lista. */
    private var edgeScrubbing = false

    /**
     * Gesto em andamento: PENDING (tela inicial, ainda decidindo a direção), DRAWER_PENDING
     * (gaveta aberta, esperando ver se é para o lado), SCROLLING (lista seguindo o dedo),
     * SIDE (gaveta entrando/saindo pelo lado), CONSUMED (resto do toque ignorado).
     */
    private enum class HomeDrag { NONE, PENDING, DRAWER_PENDING, SCROLLING, SIDE, CONSUMED }
    private enum class OpenMode { ANIMATED, INSTANT, SEARCH }

    private var homeDrag = HomeDrag.NONE
    private var downRawX = 0f
    private var downInBottomZone = false
    private var downRawY = 0f
    private var lastRawY = 0f
    private var scrollRemainder = 0f
    private var velocity: VelocityTracker? = null
    private var touchSlop = 0
    private var minFling = 0
    private var maxFling = 0

    private val homePad = Rect()
    private val drawerPad = Rect()

    private val reloadRunnable = Runnable { loadAppsAsync() }

    private val launcherCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach { changed(it) }

        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            packageNames.forEach { changed(it) }

        private fun changed(packageName: String) {
            icons.drop(packageName) // o ícone pode ter mudado na atualização
            scheduleReload()
        }
    }

    // ------------------------------------------------------------------ ciclo de vida

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = Prefs(this)
        repo = AppRepository(this)
        launcherApps = getSystemService(LauncherApps::class.java)!!
        imm = getSystemService(InputMethodManager::class.java)!!
        sheet = Sheet(this)
        icons = IconCache(this)
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(applicationContext, WIDGET_HOST_ID)
        edgeEnabled = prefs.edgeScroll
        iconStyle = prefs.iconStyle
        blocksStyle = prefs.blocksStyle
        openSideways = prefs.openSideways

        root = findViewById(R.id.root)
        homeLayer = findViewById(R.id.homeLayer)
        home = findViewById(R.id.home)
        homeEdge = findViewById(R.id.homeEdge)
        edgePill = findViewById(R.id.edgePill)
        bottomZone = findViewById(R.id.bottomZone)
        widgetsView = findViewById(R.id.widgets)
        favoritesView = findViewById(R.id.favorites)
        homeEmpty = findViewById(R.id.homeEmpty)
        defaultBanner = findViewById(R.id.defaultBanner)
        drawer = findViewById(R.id.drawer)
        listFrame = findViewById(R.id.listFrame)
        search = findViewById(R.id.search)
        clearSearch = findViewById(R.id.clearSearch)
        appList = findViewById(R.id.appList)
        webSearch = findViewById(R.id.webSearch)
        scrubber = findViewById(R.id.scrubber)
        letterBubble = findViewById(R.id.letterBubble)
        library = findViewById(R.id.library)
        folder = findViewById(R.id.folder)
        folderPanel = findViewById(R.id.folderPanel)
        folderTitle = findViewById(R.id.folderTitle)
        folderGrid = findViewById(R.id.folderGrid)
        homeSearch = findViewById(R.id.homeSearch)

        setupWindow()
        setupHome()
        restoreWidgets()
        setupDrawer()
        setupLibrary()
        setupGlass()
        applyDrawerStyle()
        gestures = GestureDetector(this, SwipeListener())
        ViewConfiguration.get(this).let {
            touchSlop = it.scaledTouchSlop
            minFling = it.scaledMinimumFlingVelocity
            maxFling = it.scaledMaximumFlingVelocity
        }

        launcherApps.registerCallback(launcherCallback, mainHandler)
        loadAppsAsync()
    }

    override fun onResume() {
        super.onResume()
        updateDrawerBackground() // o papel de parede pode ter mudado
        defaultBanner.visibility = if (isDefaultHome()) View.GONE else View.VISIBLE
    }

    override fun onStart() {
        super.onStart()
        try {
            widgetHost.startListening() // widgets voltam a se atualizar
        } catch (_: Exception) {
        }
    }

    override fun onStop() {
        super.onStop()
        // Ao abrir um app (ou apagar a tela), volta para a tela inicial limpa.
        if (!drawerOpen) abortSideTransition()
        closeDrawer(animate = false)
        try {
            widgetHost.stopListening()
        } catch (_: Exception) {
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Botão "início" pressionado com o launcher já aberto.
        if (drawerOpen) closeDrawer(animate = true)
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 31) {
            @Suppress("UNCHECKED_CAST")
            (blurListener as? java.util.function.Consumer<Boolean>)?.let {
                windowManager.removeCrossWindowBlurEnabledListener(it)
            }
        }
        launcherApps.unregisterCallback(launcherCallback)
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Usado apenas no Android 12 ou anterior")
    override fun onBackPressed() {
        // Na tela inicial, "voltar" não faz nada (comportamento padrão de launcher).
        if (drawerOpen) onDrawerBack()
    }

    /** Voltar dentro da gaveta: fecha primeiro a categoria aberta, depois a gaveta. */
    private fun onDrawerBack() {
        if (folder.visibility == View.VISIBLE) closeFolder(animate = true) else closeDrawer(animate = true)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_HOME_ROLE && resultCode != RESULT_OK && !isDefaultHome()) {
            openHomeSettings()
        }
        if (requestCode == REQ_BIND_WIDGET || requestCode == REQ_CONFIGURE_WIDGET) {
            val id = pendingWidgetId
            pendingWidgetId = -1
            if (id == -1) return
            if (resultCode != RESULT_OK) {
                widgetHost.deleteAppWidgetId(id)
            } else if (requestCode == REQ_BIND_WIDGET) {
                val info = widgetManager.getAppWidgetInfo(id)
                if (info == null) widgetHost.deleteAppWidgetId(id) else configureOrAddWidget(id, info)
            } else {
                finishAddWidget(id)
            }
        }
    }

    // ------------------------------------------------------------------ widgets

    private fun showWidgetPicker() {
        val userManager = getSystemService(UserManager::class.java)!!
        val pm = packageManager
        val providers = userManager.userProfiles.flatMap { user ->
            try {
                widgetManager.getInstalledProvidersForProfile(user)
            } catch (_: Exception) {
                emptyList()
            }
        }.filter {
            Build.VERSION.SDK_INT < 28 || it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0
        }
        if (providers.isEmpty()) {
            toast(getString(R.string.widgets_none))
            return
        }
        fun appName(pkg: String) = try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
        val iconPx = dp(SHEET_ICON_DP)
        val entries = providers.map { info ->
            Triple(info, info.loadLabel(pm) ?: "", appName(info.provider.packageName))
        }.sortedWith(
            // A barra de pesquisa do Google primeiro; depois por app e nome do widget.
            compareBy<Triple<AppWidgetProviderInfo, String, String>>(
                { if (it.first.provider.packageName == GOOGLE_SEARCH_PACKAGE) 0 else 1 },
                { it.third.lowercase() },
                { it.second.lowercase() },
            ),
        )
        val items = entries.map { (info, label, app) ->
            val icon = try {
                info.loadIcon(this, resources.displayMetrics.densityDpi)?.apply { setBounds(0, 0, iconPx, iconPx) }
            } catch (_: Exception) {
                null
            }
            Sheet.Item(label.ifBlank { app }, detail = app, icon = icon) { addWidget(info) }
        }
        sheet.show(getString(R.string.widgets_title), items)
    }

    private fun addWidget(info: AppWidgetProviderInfo) {
        val id = widgetHost.allocateAppWidgetId()
        val bound = try {
            widgetManager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)
        } catch (_: Exception) {
            false
        }
        if (bound) {
            configureOrAddWidget(id, info)
            return
        }
        // Primeira vez: o Android pergunta se o Lista pode criar widgets.
        pendingWidgetId = id
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        try {
            startActivityForResult(intent, REQ_BIND_WIDGET)
        } catch (_: Exception) {
            pendingWidgetId = -1
            widgetHost.deleteAppWidgetId(id)
            toast(getString(R.string.widget_failed))
        }
    }

    private fun configureOrAddWidget(id: Int, info: AppWidgetProviderInfo) {
        val optional = Build.VERSION.SDK_INT >= 31 &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure == null || optional) {
            finishAddWidget(id)
            return
        }
        pendingWidgetId = id
        try {
            widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE_WIDGET, null)
        } catch (_: Exception) {
            pendingWidgetId = -1
            widgetHost.deleteAppWidgetId(id)
            toast(getString(R.string.widget_failed))
        }
    }

    private fun finishAddWidget(id: Int) {
        prefs.widgets = prefs.widgets + (id to 0)
        if (!addWidgetView(id, 0)) toast(getString(R.string.widget_failed))
    }

    private fun restoreWidgets() {
        val kept = ArrayList<Pair<Int, Int>>()
        for ((id, height) in prefs.widgets) {
            if (addWidgetView(id, height)) {
                kept += id to height
            } else {
                // App do widget foi desinstalado: libera o espaço.
                try {
                    widgetHost.deleteAppWidgetId(id)
                } catch (_: Exception) {
                }
            }
        }
        if (kept != prefs.widgets) prefs.widgets = kept
    }

    private fun addWidgetView(id: Int, heightDp: Int): Boolean {
        val info = widgetManager.getAppWidgetInfo(id)
        val view: View = testWidgetFactory?.invoke(id)
            ?: info?.let {
                try {
                    widgetHost.createView(this, id, it)
                } catch (_: Exception) {
                    null
                }
            }
            ?: return false
        val height = if (heightDp > 0) heightDp else defaultWidgetHeight(info)
        val frame = WidgetFrame(this).apply {
            tag = id
            addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            onLongPress = { showWidgetMenu(id, info) }
        }
        widgetsView.addView(
            frame,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(height)).apply { topMargin = dp(8) },
        )
        (view as? AppWidgetHostView)?.let { updateWidgetSize(it, height) }
        return true
    }

    private fun defaultWidgetHeight(info: AppWidgetProviderInfo?): Int {
        val minDp = info?.let { (it.minHeight / resources.displayMetrics.density).toInt() } ?: 0
        return minDp.coerceIn(WIDGET_MIN_DP, 320)
    }

    @Suppress("DEPRECATION")
    private fun updateWidgetSize(view: AppWidgetHostView, heightDp: Int) {
        val density = resources.displayMetrics.density
        val widthDp = (resources.displayMetrics.widthPixels - homePad.left - homePad.right) / density + 32
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                view.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp.toFloat())))
            } else {
                view.updateAppWidgetSize(null, widthDp.toInt(), heightDp, widthDp.toInt(), heightDp)
            }
        } catch (_: Exception) {
        }
    }

    private fun showWidgetMenu(id: Int, info: AppWidgetProviderInfo?) {
        homeDrag = HomeDrag.NONE
        val title = info?.loadLabel(packageManager)?.takeIf { it.isNotBlank() } ?: getString(R.string.widget_default_name)
        val items = listOf(
            Sheet.Item(getString(R.string.widget_taller), endIcon = menuIcon(R.drawable.ic_menu_plus)) { resizeWidget(id, +WIDGET_STEP_DP) },
            Sheet.Item(getString(R.string.widget_shorter), endIcon = menuIcon(R.drawable.ic_menu_minus)) { resizeWidget(id, -WIDGET_STEP_DP) },
            Sheet.Item(getString(R.string.widget_remove), group = 1, danger = true, endIcon = menuIcon(R.drawable.ic_menu_trash)) {
                removeWidget(id)
            },
        )
        sheet.show(title, items)
    }

    private fun resizeWidget(id: Int, deltaDp: Int) {
        val frame = widgetsView.findViewWithTag<View>(id) ?: return
        val current = (frame.layoutParams.height / resources.displayMetrics.density).toInt()
        val height = (current + deltaDp).coerceIn(WIDGET_MIN_DP, 480)
        frame.layoutParams = frame.layoutParams.apply { this.height = dp(height) }
        prefs.widgets = prefs.widgets.map { if (it.first == id) id to height else it }
        ((frame as? ViewGroup)?.getChildAt(0) as? AppWidgetHostView)?.let { updateWidgetSize(it, height) }
    }

    private fun removeWidget(id: Int) {
        widgetsView.findViewWithTag<View>(id)?.let { widgetsView.removeView(it) }
        prefs.widgets = prefs.widgets.filter { it.first != id }
        try {
            widgetHost.deleteAppWidgetId(id)
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ janela / insets

    @Suppress("DEPRECATION")
    private fun setupWindow() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        homePad.set(home.paddingLeft, home.paddingTop, home.paddingRight, home.paddingBottom)
        drawerPad.set(drawer.paddingLeft, drawer.paddingTop, drawer.paddingRight, drawer.paddingBottom)

        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            val ime: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                top = bars.top
                bottom = bars.bottom
                ime = insets.getInsets(WindowInsets.Type.ime()).bottom
                imeVisible = insets.isVisible(WindowInsets.Type.ime())
            } else {
                top = insets.systemWindowInsetTop
                bottom = insets.stableInsetBottom
                ime = insets.systemWindowInsetBottom
                imeVisible = ime > bottom + dp(80)
            }
            home.setPadding(homePad.left, homePad.top + top, homePad.right, homePad.bottom + bottom)
            drawer.setPadding(drawerPad.left, drawerPad.top + top, drawerPad.right, drawerPad.bottom + max(bottom, ime))
            insets
        }

        // Com navegação por gestos, a borda direita também é o gesto de "voltar".
        // Reserva o trecho do meio para a barra de letras (o sistema aceita até 200dp).
        if (Build.VERSION.SDK_INT >= 29) {
            val exclude = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val h = v.height
                val band = min(h, dp(200))
                val zone = min(v.width, dp(EDGE_ZONE_DP))
                v.systemGestureExclusionRects = listOf(Rect(v.width - zone, (h - band) / 2, v.width, (h + band) / 2))
            }
            homeEdge.addOnLayoutChangeListener(exclude)
            scrubber.addOnLayoutChangeListener(exclude)
        }
    }

    // ------------------------------------------------------------------ tela inicial

    private fun setupHome() {
        val clock = findViewById<TextClock>(R.id.clock)
        val date = findViewById<TextClock>(R.id.date)
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM")
        date.format12Hour = pattern
        date.format24Hour = pattern

        clock.setOnClickListener { safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        date.setOnClickListener {
            safeStart(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
        }
        defaultBanner.setOnClickListener { requestDefaultHome() }
        homeSearch.setOnClickListener { openDrawer(OpenMode.SEARCH) }
        Glass.liquidPress(homeSearch)
        Glass.liquidPress(defaultBanner, pressedScale = 0.95f)
        homeSearch.visibility = if (prefs.homeSearchPill) View.VISIBLE else View.INVISIBLE
        home.setOnLongClickListener { showSettings(); true }
    }

    private fun renderFavorites() {
        favoritesView.removeAllViews()
        val favs = prefs.favorites.mapNotNull { byKey[it] }
        homeEmpty.visibility = if (favs.isEmpty() && rawApps.isNotEmpty()) View.VISIBLE else View.GONE
        homeEmpty.setText(if (openSideways) R.string.home_empty_side else R.string.home_empty)
        val inflater = LayoutInflater.from(this)
        for (app in favs) {
            val tv = inflater.inflate(R.layout.item_home_app, favoritesView, false) as TextView
            tv.text = app.label
            tv.setCompoundDrawablesRelative(icons.drawable(app.key, dp(HOME_ICON_DP), iconStyle), null, null, null)
            tv.setOnClickListener { launch(app, it) }
            tv.setOnLongClickListener { showFavoriteMenu(app); true }
            Glass.liquidPress(tv, pressedScale = 0.96f)
            favoritesView.addView(tv)
        }
    }

    // ------------------------------------------------------------------ lista de apps

    private fun setupDrawer() {
        val listIconPx = dp(LIST_ICON_DP)
        adapter = AppListAdapter(LayoutInflater.from(this)) { app -> icons.drawable(app.key, listIconPx, iconStyle) }
        appList.adapter = adapter
        // O desfoque do papel de parede acompanha a gaveta aparecendo/sumindo.
        drawer.animate().setUpdateListener { if (!openedSideways) applyBackdrop(drawer.alpha) }
        rowsIn = LayoutAnimationController(AnimationUtils.loadAnimation(this, R.anim.row_in), 0.06f)
        appList.setOnItemClickListener { _, view, pos, _ -> launch(adapter.getItem(pos), view) }
        appList.setOnItemLongClickListener { _, _, pos, _ -> showAppMenu(adapter.getItem(pos)); true }
        appList.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
            }

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) = updateCurrentLetter()
        })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                applyFilter()
                appList.setSelection(0)
            }
        })
        search.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || enter) {
                launchTopResult(); true
            } else {
                false
            }
        }
        clearSearch.setOnClickListener { search.setText("") }
        // No modo Blocos, tocar na busca mostra a lista de A a Z (como no iPhone).
        search.setOnFocusChangeListener { _, _ -> updateDrawerContent() }
        webSearch.setOnClickListener { searchWeb(search.text.toString()) }

        scrubber.onScrub = { index, fraction, y -> scrubTo(index, fraction, y) }
        scrubber.onRelease = {
            adapter.activeSection = null
            letterBubble.animate().cancel()
            letterBubble.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).setDuration(180).withEndAction {
                letterBubble.visibility = View.GONE
            }.start()
        }
    }

    /**
     * Rola a lista acompanhando o dedo: a letra sob o dedo vai para o topo e,
     * dentro de cada letra, a posição do dedo escolhe o app (rolagem contínua).
     */
    private fun scrubTo(index: Int, fraction: Float, y: Float) {
        if (index !in sections.indices || drawerApps.isEmpty()) return
        val (letter, start) = sections[index]
        val end = if (index + 1 < sections.size) sections[index + 1].second else drawerApps.size
        val exact = start + fraction * (end - start)
        val item = exact.toInt().coerceIn(0, drawerApps.size - 1)
        val rowHeight = appList.getChildAt(0)?.height?.takeIf { it > 0 } ?: dp(56)
        appList.setSelectionFromTop(item, -((exact - item) * rowHeight).toInt())
        adapter.activeSection = letter

        if (imeVisible) hideKeyboard()
        val size = dp(68).toFloat()
        letterBubble.text = letter.toString()
        letterBubble.translationY = (y - size / 2f).coerceIn(0f, max(0f, listFrame.height - size))
        if (letterBubble.visibility != View.VISIBLE) {
            letterBubble.animate().cancel()
            letterBubble.alpha = 0f
            letterBubble.scaleX = 0.7f
            letterBubble.scaleY = 0.7f
            letterBubble.visibility = View.VISIBLE
            letterBubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start()
        }
    }

    private fun applyFilter() {
        val query = search.text.toString()
        val searching = query.isNotBlank()
        val results = if (searching) AppSearch.filter(drawerApps, query) else drawerApps
        adapter.submit(results, sections = !searching, markFirst = searching && results.isNotEmpty())
        clearSearch.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
        val showRail = !searching && results.size > MIN_APPS_FOR_RAIL
        scrubber.visibility = if (showRail) View.VISIBLE else View.GONE
        if (searching && results.isEmpty()) {
            webSearch.text = getString(R.string.search_web, query.trim())
            webSearch.visibility = View.VISIBLE
        } else {
            webSearch.visibility = View.GONE
        }
        updateDrawerContent()
    }

    /** Blocos quando não está buscando; lista de A a Z ao buscar (ou sempre, no modo Lista). */
    private fun updateDrawerContent() {
        val showLibrary = blocksStyle && search.text.isEmpty() && !search.hasFocus()
        library.visibility = if (showLibrary) View.VISIBLE else View.GONE
        listFrame.visibility = if (showLibrary) View.GONE else View.VISIBLE
    }

    private fun applyDrawerStyle() {
        search.hint = getString(if (blocksStyle) R.string.library_hint else R.string.search_hint)
        updateDrawerContent()
        updateEdge()
        renderFavorites()
        if (blocksStyle) {
            renderLibrary()
            loadIconsAsync()
        }
    }

    /** A barra de letras na borda da tela inicial só existe no modo Lista aberto para cima. */
    private fun edgeAvailable() = edgeEnabled && !blocksStyle && !openSideways

    private fun updateEdge() {
        val show = edgeAvailable() && drawerApps.size > MIN_APPS_FOR_RAIL
        edgePill.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun launchTopResult() {
        if (adapter.count > 0) {
            launch(adapter.getItem(0), appList.getChildAt(0))
        } else if (search.text.isNotBlank()) {
            searchWeb(search.text.toString())
        }
    }

    private fun openDrawer(mode: OpenMode) {
        if (drawerOpen) return
        drawerOpen = true
        setBackCallback(true)
        onDrawerShown()
        if (mode == OpenMode.ANIMATED && openSideways) {
            // Como passar de página no iPhone: a gaveta entra pela direita.
            prepareSide()
            openedSideways = true
            animateSide(1f) { if (drawerOpen) homeLayer.visibility = View.INVISIBLE }
            return
        }
        abortSideTransition()
        openedSideways = false
        drawer.animate().cancel()
        homeLayer.animate().cancel()
        drawer.translationX = 0f
        homeLayer.translationX = 0f
        drawer.visibility = View.VISIBLE
        drawer.alpha = 0f
        if (mode == OpenMode.INSTANT) {
            // Aparece na hora: o dedo já está rolando a lista (sem animar as linhas).
            // (a lista já volta ao topo ao fechar; posicionar aqui desfaria o início do arraste)
            appList.layoutAnimation = null
            drawer.translationY = 0f
            drawer.animate().alpha(1f).setDuration(120).start()
            homeLayer.animate().alpha(0f).setDuration(100).withEndAction {
                if (drawerOpen) homeLayer.visibility = View.INVISIBLE
            }.start()
        } else {
            appList.setSelection(0)
            drawer.translationY = dp(40).toFloat()
            drawer.animate().alpha(1f).translationY(0f).setDuration(260)
                .setInterpolator(DecelerateInterpolator(2f)).start()
            appList.layoutAnimation = rowsIn
            appList.scheduleLayoutAnimation()
            homeLayer.animate().alpha(0f).translationY(-dp(24).toFloat()).setDuration(180).withEndAction {
                if (drawerOpen) homeLayer.visibility = View.INVISIBLE
            }.start()
            if (mode == OpenMode.SEARCH || prefs.autoKeyboard) showKeyboard()
        }
    }

    private fun closeDrawer(animate: Boolean) {
        if (!drawerOpen) return
        drawerOpen = false
        edgeScrubbing = false
        homeDrag = HomeDrag.NONE
        setBackCallback(false)
        hideKeyboard()
        if (search.text.isNotEmpty()) search.setText("")
        adapter.activeSection = null
        letterBubble.visibility = View.GONE
        closeFolder(animate = false)
        homeLayer.visibility = View.VISIBLE
        if (openedSideways) {
            // Volta como página: a tela inicial entra pela esquerda.
            openedSideways = false
            if (animate) {
                animateSide(0f) { if (!drawerOpen) onSideClosed() }
            } else {
                sideAnimator?.cancel()
                setSideProgress(0f)
                onSideClosed()
            }
            return
        }
        drawer.animate().cancel()
        homeLayer.animate().cancel()
        if (animate) {
            homeLayer.animate().alpha(1f).translationY(0f).setDuration(220).start()
            drawer.animate().alpha(0f).translationY(dp(40).toFloat()).setDuration(180).withEndAction {
                if (!drawerOpen) {
                    // INVISIBLE (e não GONE): a lista continua medida, pronta para o próximo arraste.
                    drawer.visibility = View.INVISIBLE
                    drawer.translationY = 0f
                    resetListToTop()
                    library.scrollTo(0, 0)
                    applyBackdrop(0f)
                }
            }.start()
        } else {
            homeLayer.alpha = 1f
            homeLayer.translationY = 0f
            drawer.alpha = 0f
            drawer.translationY = 0f
            drawer.visibility = View.INVISIBLE
            resetListToTop()
            library.scrollTo(0, 0)
            applyBackdrop(0f)
        }
    }

    private fun resetListToTop() {
        appList.smoothScrollBy(0, 0) // interrompe um deslize que ainda esteja em andamento
        appList.setSelection(0)
    }

    private fun setBackCallback(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < 33) return
        val dispatcher = onBackInvokedDispatcher
        if (enabled && backCallback == null) {
            val cb = OnBackInvokedCallback { onDrawerBack() }
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
            backCallback = cb
        } else if (!enabled && backCallback != null) {
            dispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
            backCallback = null
        }
    }

    private fun showKeyboard() {
        search.requestFocus()
        search.postDelayed({ imm.showSoftInput(search, 0) }, 120)
    }

    private fun hideKeyboard() {
        imm.hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
    }

    // ------------------------------------------------------------------ gestos

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            edgeScrubbing = !drawerOpen && inEdgeZone(ev)
            if (edgeScrubbing) openDrawer(OpenMode.INSTANT)
            homeDrag = when {
                edgeScrubbing -> HomeDrag.NONE
                !drawerOpen -> HomeDrag.PENDING
                openSideways && folder.visibility != View.VISIBLE && !search.hasFocus() -> HomeDrag.DRAWER_PENDING
                else -> HomeDrag.NONE
            }
            downInBottomZone = homeDrag == HomeDrag.PENDING && inBottomZone(ev)
            downRawX = ev.rawX
            downRawY = ev.rawY
            downListAtTop = contentAtTop()
            downOnScrubber = scrubber.isShown && isInside(scrubber, ev)
        }
        if (edgeScrubbing) {
            // Repassa o arraste da borda da tela inicial direto para a barra de letras.
            forwardToScrubber(ev)
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) edgeScrubbing = false
            return true
        }

        when (homeDrag) {
            HomeDrag.PENDING -> {
                if (action == MotionEvent.ACTION_MOVE) {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.2f) {
                        val up = dy < 0
                        if (up && !downInBottomZone && openSideways) {
                            // Abrindo pelo lado: arrastar para cima não faz nada (como no iPhone).
                            homeDrag = HomeDrag.NONE
                        } else {
                            // Virou arraste vertical: tira o toque dos botões (sem clique acidental).
                            cancelChildren(ev)
                            when {
                                up && downInBottomZone -> openRecents()
                                up -> startHomeScroll(ev)
                                else -> onSwipeDown()
                            }
                            return true
                        }
                    } else if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                        if (dx < 0 && openSideways) {
                            cancelChildren(ev)
                            startSideDrag(ev, opening = true)
                            return true
                        }
                        homeDrag = HomeDrag.NONE
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    homeDrag = HomeDrag.NONE
                }
            }
            HomeDrag.DRAWER_PENDING -> {
                if (action == MotionEvent.ACTION_MOVE) {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (dx > touchSlop && dx > abs(dy) * 1.2f) {
                        // Deslizar para a direita na gaveta: volta para a tela inicial.
                        cancelChildren(ev)
                        startSideDrag(ev, opening = false)
                        return true
                    }
                    if (abs(dy) > touchSlop || -dx > touchSlop) homeDrag = HomeDrag.NONE
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    homeDrag = HomeDrag.NONE
                }
            }
            HomeDrag.SIDE -> {
                handleSideDrag(ev)
                return true
            }
            HomeDrag.SCROLLING -> {
                handleHomeScroll(ev)
                return true
            }
            HomeDrag.CONSUMED -> {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) homeDrag = HomeDrag.NONE
                return true
            }
            HomeDrag.NONE -> Unit
        }

        val handled = gestures.onTouchEvent(ev)
        if (handled && action == MotionEvent.ACTION_UP) {
            // Gesto consumido: cancela o toque para não "clicar" num app sem querer.
            cancelChildren(ev)
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun contentAtTop() =
        if (library.visibility == View.VISIBLE) !library.canScrollVertically(-1) else !appList.canScrollVertically(-1)

    // ------------------------------------------------------------------ troca para o lado (páginas)

    private fun setSideProgress(p: Float) {
        sideProgress = p
        val w = (if (root.width > 0) root.width else resources.displayMetrics.widthPixels).toFloat()
        homeLayer.translationX = -p * w
        applyBackdrop(p)
        drawer.translationX = (1f - p) * w
    }

    /** Deixa tela inicial e gaveta lado a lado, prontas para deslizar. */
    private fun prepareSide() {
        sideAnimator?.cancel()
        drawer.animate().cancel()
        homeLayer.animate().cancel()
        appList.layoutAnimation = null
        drawer.alpha = 1f
        drawer.translationY = 0f
        homeLayer.alpha = 1f
        homeLayer.translationY = 0f
        setSideProgress(sideProgress)
        drawer.visibility = View.VISIBLE
        homeLayer.visibility = View.VISIBLE
    }

    private fun animateSide(to: Float, end: () -> Unit) {
        sideAnimator?.cancel()
        val distance = abs(to - sideProgress)
        sideAnimator = ValueAnimator.ofFloat(sideProgress, to).apply {
            duration = (distance * 420).toLong().coerceIn(150L, 420L)
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { setSideProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var canceled = false
                override fun onAnimationCancel(animation: Animator) {
                    canceled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (!canceled) end()
                }
            })
            start()
        }
    }

    private fun onSideClosed() {
        applyBackdrop(0f)
        drawer.visibility = View.INVISIBLE
        drawer.translationX = 0f
        homeLayer.translationX = 0f
        sideProgress = 0f
        resetListToTop()
        library.scrollTo(0, 0)
    }

    /** Se uma troca para o lado ficou pela metade (ex.: tela apagou), volta para a tela inicial. */
    private fun abortSideTransition() {
        val moving = sideAnimator?.isRunning == true || homeDrag == HomeDrag.SIDE
        sideAnimator?.cancel()
        if (moving && !drawerOpen) {
            setSideProgress(0f)
            onSideClosed()
        }
        if (homeDrag == HomeDrag.SIDE) homeDrag = HomeDrag.NONE
    }

    private fun startSideDrag(ev: MotionEvent, opening: Boolean) {
        homeDrag = HomeDrag.SIDE
        if (opening) {
            onDrawerShown()
        } else if (!openedSideways) {
            // Gaveta aberta de outro jeito (ex.: busca): passa a se comportar como página.
            sideProgress = 1f
        }
        hideKeyboard()
        prepareSide()
        sideStartX = ev.rawX
        sideStartProgress = sideProgress
        velocity?.recycle()
        velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
    }

    private fun handleSideDrag(ev: MotionEvent) {
        val tracker = velocity
        tracker?.addMovement(ev)
        val w = (if (root.width > 0) root.width else resources.displayMetrics.widthPixels).toFloat()
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE ->
                setSideProgress((sideStartProgress - (ev.rawX - sideStartX) / w).coerceIn(0f, 1f))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                var vx = 0f
                if (tracker != null) {
                    tracker.computeCurrentVelocity(1000, maxFling.toFloat())
                    vx = tracker.xVelocity
                }
                velocity?.recycle()
                velocity = null
                homeDrag = HomeDrag.NONE
                // Um "peteleco" decide pela direção; devagar, decide por ter passado da metade.
                val flick = dp(SIDE_FLICK_DP_PER_S).toFloat()
                val open = when {
                    vx < -flick -> true
                    vx > flick -> false
                    else -> sideProgress > 0.5f
                }
                if (open != drawerOpen) root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                if (open) {
                    if (!drawerOpen) {
                        drawerOpen = true
                        setBackCallback(true)
                    }
                    openedSideways = true
                    animateSide(1f) { if (drawerOpen) homeLayer.visibility = View.INVISIBLE }
                } else if (drawerOpen) {
                    openedSideways = true
                    closeDrawer(animate = true)
                } else {
                    animateSide(0f) { if (!drawerOpen) onSideClosed() }
                }
            }
        }
    }

    private fun cancelChildren(ev: MotionEvent) {
        val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    /** Arrastar para cima na tela inicial: a lista aparece e passa a seguir o dedo. */
    private fun startHomeScroll(ev: MotionEvent) {
        homeDrag = HomeDrag.SCROLLING
        openDrawer(OpenMode.INSTANT)
        lastRawY = ev.rawY
        scrollRemainder = 0f
        velocity?.recycle()
        velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
    }

    private fun handleHomeScroll(ev: MotionEvent) {
        val tracker = velocity
        tracker?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                // Dedo sobe -> lista avança (como rolar a própria lista).
                scrollRemainder += lastRawY - ev.rawY
                lastRawY = ev.rawY
                val px = scrollRemainder.toInt()
                if (px != 0) {
                    if (library.visibility == View.VISIBLE) library.scrollBy(0, px) else appList.scrollListBy(px)
                    scrollRemainder -= px
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (ev.actionMasked == MotionEvent.ACTION_UP && tracker != null) {
                    // Ao soltar, continua deslizando com o embalo do dedo.
                    tracker.computeCurrentVelocity(1000, maxFling.toFloat())
                    val vy = tracker.yVelocity
                    if (abs(vy) > minFling) {
                        if (library.visibility == View.VISIBLE) library.fling(-vy.roundToInt()) else appList.fling(-vy.roundToInt())
                    }
                }
                velocity?.recycle()
                velocity = null
                homeDrag = HomeDrag.NONE
            }
        }
    }

    /** Faixa de baixo da tela inicial (abaixo dos apps fixados). */
    private fun inBottomZone(ev: MotionEvent): Boolean {
        if (bottomZone.height == 0) return false
        val loc = IntArray(2)
        bottomZone.getLocationOnScreen(loc)
        return ev.rawY >= loc[1]
    }

    /** Deslizar para cima a partir de baixo: painel com os apps usados por último. */
    private fun openRecents() {
        homeDrag = HomeDrag.CONSUMED
        val full = hasUsageAccess()
        executor.execute {
            val recents = try {
                recentApps(full)
            } catch (_: Exception) {
                emptyList()
            }
            mainHandler.post { if (!isDestroyed) showRecents(recents, full) }
        }
    }

    private fun showRecents(recents: List<Pair<AppEntry, Long>>, full: Boolean) {
        val now = System.currentTimeMillis()
        val items = ArrayList<Sheet.Item>()
        for ((app, time) in recents) {
            val icon = icons.drawable(app.key, dp(SHEET_ICON_DP), iconStyle)
            items += Sheet.Item(app.label, detail = timeAgo(now - time), icon = icon) { launch(app, null) }
        }
        if (!full) {
            items += Sheet.Item(getString(R.string.recents_more), detail = getString(R.string.recents_more_hint), group = 1) {
                openUsageAccessSettings()
            }
        }
        val message = if (recents.isEmpty()) getString(R.string.recents_empty) else null
        sheet.show(getString(R.string.recents_title), items, message = message)
    }

    /**
     * Apps usados por último. Com "Acesso aos dados de uso" ativo, vem do sistema (inclui apps
     * abertos por notificação); sem ele, do histórico do próprio Lista.
     */
    private fun recentApps(full: Boolean): List<Pair<AppEntry, Long>> {
        val lastUse = HashMap<String, Long>() // pacote -> horário
        val viaLauncher = HashMap<String, AppEntry>() // pacote -> entrada exata aberta pelo Lista
        for ((key, time) in prefs.launchHistory()) {
            val app = resolveKey(key) ?: continue
            if (time > (lastUse[app.packageName] ?: 0L)) lastUse[app.packageName] = time
            viaLauncher.putIfAbsent(app.packageName, app)
        }
        if (full) {
            for ((pkg, time) in queryUsage()) if (time > (lastUse[pkg] ?: 0L)) lastUse[pkg] = time
        }
        val homes = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }.toSet()
        return lastUse.entries
            .filter { it.key != packageName && it.key !in homes }
            .sortedByDescending { it.value }
            .mapNotNull { (pkg, time) ->
                val app = viaLauncher[pkg] ?: allApps.firstOrNull { it.packageName == pkg && it.raw.isMainProfile }
                app?.let { it to time }
            }
            .take(MAX_RECENTS)
    }

    /** Último uso de cada pacote nos últimos dias (precisa de "Acesso aos dados de uso"). */
    private fun queryUsage(): Map<String, Long> {
        val usm = getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val last = HashMap<String, Long>()
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - RECENTS_WINDOW_MS, end) ?: return emptyMap()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            @Suppress("DEPRECATION")
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && e.timeStamp > (last[e.packageName] ?: 0L)) {
                last[e.packageName] = e.timeStamp
            }
        }
        return last
    }

    private fun hasUsageAccess(): Boolean = try {
        val ops = getSystemService(AppOpsManager::class.java)!!
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        if (mode == AppOpsManager.MODE_DEFAULT) {
            checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    } catch (_: Exception) {
        false
    }

    private fun openUsageAccessSettings() {
        toast(getString(R.string.recents_more_message))
        try {
            // Em muitos aparelhos já abre direto na chave do Lista.
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", packageName, null)))
        } catch (_: Exception) {
            safeStart(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
    }

    private fun timeAgo(ms: Long): String {
        val min = ms / 60_000
        return when {
            min < 1 -> getString(R.string.time_now)
            min < 60 -> getString(R.string.time_min, min.toInt())
            min < 24 * 60 -> getString(R.string.time_hours, (min / 60).toInt())
            else -> getString(R.string.time_days, (min / (24 * 60)).toInt())
        }
    }

    /** Arrastar para baixo na tela inicial: busca com teclado (padrão) ou notificações. */
    private fun onSwipeDown() {
        homeDrag = HomeDrag.CONSUMED
        if (prefs.swipeDownSearch) openDrawer(OpenMode.SEARCH) else expandNotifications()
    }

    /** Destaca na barra de letras a letra do primeiro app visível. */
    private fun updateCurrentLetter() {
        if (search.text.isNotEmpty() || sections.isEmpty()) {
            scrubber.currentIndex = -1
            return
        }
        val first = appList.firstVisiblePosition
        var lo = 0
        var hi = sections.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (sections[mid].second <= first) lo = mid else hi = mid - 1
        }
        scrubber.currentIndex = lo
    }

    private fun inEdgeZone(ev: MotionEvent): Boolean {
        if (!edgeAvailable() || scrubber.visibility != View.VISIBLE || scrubber.letters.isEmpty()) return false
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        if (ev.rawX < rootLoc[0] + root.width - dp(EDGE_ZONE_DP)) return false
        val loc = IntArray(2)
        scrubber.getLocationOnScreen(loc)
        return ev.rawY >= loc[1] && ev.rawY <= loc[1] + scrubber.height
    }

    private fun forwardToScrubber(ev: MotionEvent) {
        val loc = IntArray(2)
        scrubber.getLocationOnScreen(loc)
        val e = MotionEvent.obtain(ev)
        e.setLocation(ev.rawX - loc[0], ev.rawY - loc[1])
        scrubber.handleTouch(e, force = true)
        e.recycle()
    }

    private inner class SwipeListener : GestureDetector.SimpleOnGestureListener() {
        private val minVelocity = ViewConfiguration.get(this@MainActivity).scaledMinimumFlingVelocity * 2

        override fun onDown(e: MotionEvent) = false

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val start = e1 ?: return false
            val dy = e2.y - start.y
            val dx = e2.x - start.x
            if (abs(dy) < dp(56) || abs(dy) < abs(dx) * 1.3f || abs(velocityY) < minVelocity) return false

            if (drawerOpen && dy > 0 && downListAtTop && !downOnScrubber && folder.visibility != View.VISIBLE) {
                if (imeVisible) hideKeyboard() else closeDrawer(animate = true)
                return true
            }
            return false
        }
    }

    private fun isInside(view: View, ev: MotionEvent): Boolean {
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return ev.rawX >= loc[0] && ev.rawX <= loc[0] + view.width &&
            ev.rawY >= loc[1] && ev.rawY <= loc[1] + view.height
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotifications() {
        try {
            val service = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
        } catch (_: Throwable) {
            // Alguns aparelhos bloqueiam: apenas ignora.
        }
    }

    // ------------------------------------------------------------------ carregar apps

    private fun scheduleReload() {
        mainHandler.removeCallbacks(reloadRunnable)
        mainHandler.postDelayed(reloadRunnable, 300)
    }

    private fun loadAppsAsync() {
        testApps?.let {
            onAppsLoaded(it)
            return
        }
        executor.execute {
            val raw = try {
                repo.loadRaw()
            } catch (_: Exception) {
                null
            }
            if (raw != null) mainHandler.post { if (!isDestroyed) onAppsLoaded(raw) }
        }
    }

    private fun onAppsLoaded(raw: List<RawApp>) {
        rawApps = raw
        rebuild()
        loadIconsAsync()
    }

    /** Desenha em segundo plano os ícones que ainda não estão no cache. */
    private fun loadIconsAsync() {
        // As caixas da Biblioteca sempre usam ícones, mesmo com "Sem ícones" na lista.
        if (iconStyle == IconCache.Style.NONE && !blocksStyle) return
        val missing = icons.missing(rawApps)
        if (missing.isEmpty()) return
        executor.execute {
            val rendered = HashMap<String, android.graphics.Bitmap>()
            for (app in missing) icons.render(app)?.let { rendered[app.key] = it }
            mainHandler.post {
                if (!isDestroyed) {
                    icons.putAll(rendered)
                    adapter.notifyDataSetChanged()
                    renderFavorites()
                    if (blocksStyle) library.refresh()
                }
            }
        }
    }

    /** Recalcula a lista a partir de rawApps + preferências (renomear/ocultar não recarregam do sistema). */
    private fun rebuild() {
        allApps = repo.buildEntries(rawApps, prefs.customNames())
        byKey = allApps.associateBy { it.key }

        // Se a activity de um favorito mudou (atualização do app), reaproveita pelo pacote.
        if (rawApps.isNotEmpty()) {
            val fixed = prefs.favorites.map { key -> resolveKey(key)?.key ?: key }.distinct()
            if (fixed != prefs.favorites) prefs.favorites = fixed
            if (!prefs.initialized) {
                prefs.favorites = defaultFavorites()
                prefs.initialized = true
            }
        }

        val hidden = prefs.hidden
        drawerApps = allApps.filter { it.key !in hidden }
        val list = ArrayList<Pair<Char, Int>>()
        val seen = HashSet<Char>()
        drawerApps.forEachIndexed { i, app -> if (seen.add(app.section)) list += app.section to i }
        sections = list
        scrubber.setLetters(list.map { it.first })

        renderFavorites()
        applyFilter()
        updateEdge()
        if (blocksStyle) renderLibrary()
    }

    private fun resolveKey(key: String): AppEntry? {
        byKey[key]?.let { return it }
        val pkg = key.substringBefore('/')
        val serial = key.substringAfterLast('#')
        return allApps.firstOrNull { it.packageName == pkg && it.key.substringAfterLast('#') == serial }
    }

    /** Primeira execução: telefone, WhatsApp, mensagens, câmera e navegador, se existirem. */
    private fun defaultFavorites(): List<String> {
        val pm = packageManager
        fun handler(intent: Intent): String? = try {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }

        val sms = try {
            Telephony.Sms.getDefaultSmsPackage(this)
        } catch (_: Exception) {
            null
        }
        val packages = listOf(
            handler(Intent(Intent.ACTION_DIAL)),
            "com.whatsapp",
            sms,
            handler(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
            handler(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))),
        )
        return packages.filterNotNull().filter { it != "android" }.distinct()
            .mapNotNull { pkg -> allApps.firstOrNull { it.packageName == pkg && it.raw.isMainProfile }?.key }
            .take(MAX_FAVORITES)
    }

    // ------------------------------------------------------------------ Biblioteca de Apps (blocos)

    private fun setupLibrary() {
        library.iconFor = { app, size -> icons.drawable(app.key, size, libraryIconStyle()) }
        library.onLaunch = { app, view -> launch(app, view) }
        library.onAppLongPress = { app -> showAppMenu(app) }
        library.onOpenFolder = { group, from -> openFolder(group, from) }
        folder.setOnClickListener { closeFolder(animate = true) }
    }

    private fun libraryIconStyle() = if (iconStyle == IconCache.Style.NONE) IconCache.Style.COLOR else iconStyle

    /** Ao mostrar a gaveta: atualiza as Sugestões (ordem de uso). */
    private fun onDrawerShown() {
        if (!blocksStyle) return
        renderLibrary()
        if (hasUsageAccess()) {
            executor.execute {
                val usage = try {
                    queryUsage()
                } catch (_: Exception) {
                    emptyMap()
                }
                mainHandler.post {
                    if (!isDestroyed) {
                        usageTimes = usage
                        renderLibrary()
                    }
                }
            }
        }
    }

    private fun renderLibrary() {
        val groups = libraryGroups()
        val signature = groups.joinToString("|") { g -> g.title + ":" + g.apps.joinToString(",") { it.key } }
        if (signature == librarySignature) return
        librarySignature = signature
        library.setGroups(groups)
    }

    /**
     * Caixas como no iPhone: Sugestões (mais usados), Adicionados recentemente e as categorias,
     * ordenadas pelo uso mais recente; "Outros" sempre por último.
     */
    private fun libraryGroups(): List<LibraryView.Group> {
        val apps = drawerApps
        if (apps.isEmpty()) return emptyList()
        val usedByKey = HashMap<String, Long>()
        for ((key, time) in prefs.launchHistory()) {
            val app = resolveKey(key) ?: continue
            if (time > (usedByKey[app.key] ?: 0L)) usedByKey[app.key] = time
        }
        fun used(app: AppEntry) = max(usedByKey[app.key] ?: 0L, usageTimes[app.packageName] ?: 0L)

        val groups = ArrayList<LibraryView.Group>()
        val suggestions = apps.filter { used(it) > 0 }.sortedByDescending { used(it) }.take(4)
        if (suggestions.isNotEmpty()) groups += LibraryView.Group(getString(R.string.cat_suggestions), suggestions)

        val since = System.currentTimeMillis() - RECENTLY_ADDED_MS
        val added = apps.filter { !it.raw.isSystem && it.raw.installTime > since }.sortedByDescending { it.raw.installTime }
        if (added.isNotEmpty()) groups += LibraryView.Group(getString(R.string.cat_recent), added)

        apps.groupBy { it.category }.entries
            .sortedWith(
                compareBy<Map.Entry<Category, List<AppEntry>>> { if (it.key == Category.OTHER) 1 else 0 }
                    .thenByDescending { e -> e.value.maxOf { used(it) } }
                    .thenBy { it.key.ordinal },
            )
            .forEach { (category, list) ->
                // Mais usados primeiro; empate fica em ordem alfabética (a lista já vem assim).
                groups += LibraryView.Group(getString(category.labelRes), list.sortedByDescending { used(it) })
            }
        return groups
    }

    /** Abre uma categoria: todos os apps dela, em grade, como uma pasta do iPhone. */
    private fun openFolder(group: LibraryView.Group, from: View? = null) {
        folderTitle.text = group.title
        folderGrid.removeAllViews()
        val iconPx = dp(FOLDER_ICON_DP)
        var row: LinearLayout? = null
        group.apps.forEachIndexed { i, app ->
            if (i % FOLDER_COLUMNS == 0) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    weightSum = FOLDER_COLUMNS.toFloat()
                }
                folderGrid.addView(row)
            }
            val icon = ImageView(this).apply {
                setImageDrawable(icons.drawable(app.key, iconPx, libraryIconStyle()))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val label = TextView(this).apply {
                text = app.label
                textSize = 11.5f
                setTextColor(getColor(R.color.text_primary))
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setPadding(dp(4), dp(6), dp(4), dp(10))
                addView(icon, LinearLayout.LayoutParams(iconPx, iconPx))
                addView(label, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(6)
                })
                contentDescription = app.label
                setOnClickListener { launch(app, icon) }
                setOnLongClickListener { showAppMenu(app); true }
            }
            row?.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        folder.animate().cancel()
        folderPanel.animate().cancel()
        folder.alpha = 0f
        folderPanel.alpha = 0f
        folderPanel.translationX = 0f
        folderPanel.translationY = 0f
        folderPanel.scaleX = 1f
        folderPanel.scaleY = 1f
        folder.visibility = View.VISIBLE
        root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        setFolderBlur(true)
        // Espera o painel ser medido para "crescer" a partir do bloquinho tocado.
        folderPanel.post {
            if (from != null && from.isAttachedToWindow) {
                val a = IntArray(2)
                val b = IntArray(2)
                from.getLocationOnScreen(a)
                folderPanel.getLocationOnScreen(b)
                folderPanel.translationX = (a[0] + from.width / 2f) - (b[0] + folderPanel.width / 2f)
                folderPanel.translationY = (a[1] + from.height / 2f) - (b[1] + folderPanel.height / 2f)
            }
            folderPanel.scaleX = 0.25f
            folderPanel.scaleY = 0.25f
            folder.animate().alpha(1f).setDuration(200).start()
            folderPanel.animate().alpha(1f).translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(420).setInterpolator(OvershootInterpolator(1.1f)).start()
        }
    }

    /** Desfoca a Biblioteca atrás da categoria aberta (Android 12+). */
    private fun setFolderBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT < 31) return
        folderBlur?.cancel()
        if (!prefs.glassBlur) {
            drawer.setRenderEffect(null)
            return
        }
        val max = dp(FOLDER_BLUR_DP).toFloat()
        folderBlur = ValueAnimator.ofFloat(if (on) 0f else max, if (on) max else 0f).apply {
            duration = if (on) 260L else 180L
            addUpdateListener {
                val r = it.animatedValue as Float
                drawer.setRenderEffect(if (r < 0.5f) null else RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
            }
            start()
        }
    }

    private fun closeFolder(animate: Boolean) {
        if (folder.visibility != View.VISIBLE) return
        folder.animate().cancel()
        folderPanel.animate().cancel()
        if (animate) {
            setFolderBlur(false)
            folderPanel.animate().scaleX(0.85f).scaleY(0.85f).alpha(0f)
                .setInterpolator(DecelerateInterpolator()).setDuration(180).start()
            folder.animate().alpha(0f).setDuration(180).withEndAction { folder.visibility = View.GONE }.start()
        } else {
            folderBlur?.cancel()
            if (Build.VERSION.SDK_INT >= 31) drawer.setRenderEffect(null)
            folder.visibility = View.GONE
        }
    }

    // ------------------------------------------------------------------ Liquid Glass

    private fun setupGlass() {
        findViewById<View>(R.id.searchBar).background = GlassDrawable(this, 24f, GlassDrawable.SURFACE, highlight = 0.08f)
        defaultBanner.background = GlassDrawable(this, 22f, GlassDrawable.ON_WALLPAPER, highlight = 0.16f)
        homeSearch.background = GlassDrawable(this, 22f, GlassDrawable.ON_WALLPAPER, highlight = 0.16f)
        letterBubble.background = GlassDrawable(this, 34f, GlassDrawable.PANEL, highlight = 0.1f)
        updateGlassTints()
        if (Build.VERSION.SDK_INT >= 31) {
            val listener = java.util.function.Consumer<Boolean> { enabled ->
                blurSupported = enabled && prefs.glassBlur
                updateGlassTints()
                backdropRadius = -1
                applyBackdrop(backdropLevel)
            }
            blurListener = listener
            try {
                windowManager.addCrossWindowBlurEnabledListener(mainExecutor, listener)
            } catch (_: Exception) {
                blurSupported = false
            }
        }
    }

    /** Com desfoque, o vidro pode ser mais transparente; sem ele, mais escuro para ler bem. */
    private fun updateGlassTints() {
        updateDrawerBackground()
        val inApp = Build.VERSION.SDK_INT >= 31 && prefs.glassBlur
        folder.setBackgroundColor(if (inApp) FOLDER_SCRIM_BLUR else FOLDER_SCRIM_SOLID)
        findViewById<View>(R.id.folderScroll).background = GlassDrawable(this, 34f, GlassDrawable.PANEL, highlight = 0.1f)
    }

    /**
     * Fundo da gaveta: um degradê escuro com as cores do papel de parede (como o iOS faz com o
     * papel de parede desfocado). Fica bonito mesmo se o aparelho não desfocar; quando desfoca,
     * a textura do papel de parede aparece de leve por baixo.
     */
    private fun updateDrawerBackground() {
        var top = 0xFF16161C.toInt()
        var bottom = 0xFF08080B.toInt()
        if (Build.VERSION.SDK_INT >= 27) {
            try {
                val colors = android.app.WallpaperManager.getInstance(this)
                    .getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)
                if (colors != null) {
                    val primary = colors.primaryColor.toArgb()
                    val secondary = (colors.secondaryColor ?: colors.primaryColor).toArgb()
                    top = shade(primary, 0.30f)
                    bottom = shade(secondary, 0.14f)
                }
            } catch (_: Exception) {
            }
        }
        val alpha = if (blurSupported) 0xDD else 0xF5
        drawer.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(withAlpha(top, alpha), withAlpha(bottom, alpha)),
        )
    }

    /** Escurece uma cor mantendo o tom: [keep] é quanto do brilho original sobra. */
    private fun shade(color: Int, keep: Float): Int {
        fun ch(c: Int) = (c * keep).toInt().coerceIn(0, 255)
        return android.graphics.Color.rgb(
            ch(android.graphics.Color.red(color)),
            ch(android.graphics.Color.green(color)),
            ch(android.graphics.Color.blue(color)),
        )
    }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    /** 0 = papel de parede nítido (tela inicial), 1 = totalmente desfocado (gaveta). */
    private fun applyBackdrop(level: Float) {
        backdropLevel = level
        if (Build.VERSION.SDK_INT < 31) return
        val radius = if (blurSupported) (level * dp(BACKDROP_BLUR_DP)).toInt() else 0
        if (radius == backdropRadius) return
        backdropRadius = radius
        try {
            window.setBackgroundBlurRadius(radius)
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ ações

    private fun launch(app: AppEntry, view: View?) {
        try {
            var bounds: Rect? = null
            var opts: Bundle? = null
            if (view != null && view.width > 0) {
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                bounds = Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
                opts = ActivityOptions.makeClipRevealAnimation(view, 0, 0, view.width, view.height).toBundle()
            }
            launcherApps.startMainActivity(app.raw.component, app.raw.user, bounds, opts)
            prefs.recordLaunch(app.key, System.currentTimeMillis())
        } catch (_: Exception) {
            toast(getString(R.string.toast_cant_open) + " " + app.label)
            scheduleReload()
        }
    }

    private fun searchWeb(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))
        }
    }

    private fun safeStart(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            toast(getString(R.string.toast_cant_open))
        }
    }

    private fun addFavorite(app: AppEntry) {
        val favs = prefs.favorites.filter { byKey.containsKey(it) }.toMutableList()
        if (app.key in favs) return
        if (favs.size >= MAX_FAVORITES) {
            toast(getString(R.string.toast_max, MAX_FAVORITES))
            return
        }
        favs += app.key
        prefs.favorites = favs
        renderFavorites()
        toast(getString(R.string.toast_added))
    }

    private fun removeFavorite(app: AppEntry) {
        prefs.favorites = prefs.favorites - app.key
        renderFavorites()
    }

    private fun moveFavorite(app: AppEntry, delta: Int) {
        val favs = prefs.favorites.toMutableList()
        val i = favs.indexOf(app.key)
        val j = i + delta
        if (i < 0 || j !in favs.indices) return
        favs[i] = favs[j].also { favs[j] = favs[i] }
        prefs.favorites = favs
        renderFavorites()
    }

    private fun hideApp(app: AppEntry) {
        prefs.hidden = prefs.hidden + app.key
        rebuild()
        toast(getString(R.string.toast_hidden))
    }

    private fun openAppInfo(app: AppEntry) {
        try {
            launcherApps.startAppDetailsActivity(app.raw.component, app.raw.user, null, null)
        } catch (_: Exception) {
            safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)))
        }
    }

    private fun uninstall(app: AppEntry) {
        safeStart(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null)))
    }

    private fun shortcutsFor(app: AppEntry): List<ShortcutInfo> = try {
        if (!launcherApps.hasShortcutHostPermission()) {
            emptyList()
        } else {
            val query = LauncherApps.ShortcutQuery()
                .setPackage(app.packageName)
                .setActivity(app.raw.component)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC,
                )
            launcherApps.getShortcuts(query, app.raw.user).orEmpty()
                .filter { it.isEnabled && !it.shortLabel.isNullOrBlank() }
                .sortedWith(compareBy({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
                .take(4)
        }
    } catch (_: Exception) {
        emptyList()
    }

    /** Atalhos do próprio app (ex.: conversas do WhatsApp), mostrados no topo do menu. */
    private fun shortcutItems(app: AppEntry): List<Sheet.Item> =
        shortcutsFor(app).map { s ->
            val icon = try {
                launcherApps.getShortcutIconDrawable(s, resources.displayMetrics.densityDpi)
            } catch (_: Exception) {
                null
            }
            Sheet.Item(s.shortLabel!!, group = 0, endIcon = icon, tintEndIcon = false) {
                try {
                    launcherApps.startShortcut(s, null, null)
                } catch (_: Exception) {
                    toast(getString(R.string.toast_cant_open))
                }
            }
        }

    // ------------------------------------------------------------------ menus

    private fun menuIcon(res: Int) = getDrawable(res)

    /** Ícone do app ao lado do nome no topo do menu. */
    private fun headerIcon(app: AppEntry) = icons.drawable(app.key, dp(28), libraryIconStyle())

    private fun showAppMenu(app: AppEntry) {
        val items = ArrayList(shortcutItems(app))
        items += if (app.key in prefs.favorites) {
            Sheet.Item(getString(R.string.menu_remove_home), group = 1, endIcon = menuIcon(R.drawable.ic_menu_unpin)) { removeFavorite(app) }
        } else {
            Sheet.Item(getString(R.string.menu_add_home), group = 1, endIcon = menuIcon(R.drawable.ic_menu_pin)) { addFavorite(app) }
        }
        items += Sheet.Item(getString(R.string.menu_rename), group = 1, endIcon = menuIcon(R.drawable.ic_menu_edit)) { showRename(app) }
        items += Sheet.Item(getString(R.string.menu_hide), group = 1, endIcon = menuIcon(R.drawable.ic_menu_hide)) { hideApp(app) }
        items += Sheet.Item(getString(R.string.menu_info), group = 1, endIcon = menuIcon(R.drawable.ic_menu_info)) { openAppInfo(app) }
        if (!app.raw.isSystem && app.raw.isMainProfile) {
            items += Sheet.Item(getString(R.string.menu_uninstall), group = 2, danger = true, endIcon = menuIcon(R.drawable.ic_menu_trash)) {
                uninstall(app)
            }
        }
        sheet.show(app.label, items, headerIcon = headerIcon(app))
    }

    private fun showFavoriteMenu(app: AppEntry) {
        homeDrag = HomeDrag.NONE
        val favs = prefs.favorites.filter { byKey.containsKey(it) }
        val index = favs.indexOf(app.key)
        val items = ArrayList(shortcutItems(app))
        if (index > 0) {
            items += Sheet.Item(getString(R.string.menu_move_up), group = 1, endIcon = menuIcon(R.drawable.ic_menu_up)) { moveFavorite(app, -1) }
        }
        if (index in 0 until favs.size - 1) {
            items += Sheet.Item(getString(R.string.menu_move_down), group = 1, endIcon = menuIcon(R.drawable.ic_menu_down)) { moveFavorite(app, +1) }
        }
        items += Sheet.Item(getString(R.string.menu_rename), group = 1, endIcon = menuIcon(R.drawable.ic_menu_edit)) { showRename(app) }
        items += Sheet.Item(getString(R.string.menu_info), group = 1, endIcon = menuIcon(R.drawable.ic_menu_info)) { openAppInfo(app) }
        items += Sheet.Item(getString(R.string.menu_remove_home), group = 2, danger = true, endIcon = menuIcon(R.drawable.ic_menu_unpin)) {
            removeFavorite(app)
        }
        sheet.show(app.label, items, headerIcon = headerIcon(app))
    }

    private fun showRename(app: AppEntry) {
        val renamed = app.label != app.raw.label
        sheet.showInput(
            title = getString(R.string.rename_title) + " · " + app.raw.label,
            initial = app.label,
            primary = getString(R.string.save),
            secondary = if (renamed) getString(R.string.restore) else getString(R.string.cancel),
            onPrimary = { text ->
                val name = text.trim()
                prefs.setCustomName(app.key, name.takeIf { it.isNotEmpty() && it != app.raw.label })
                rebuild()
            },
            onSecondary = {
                if (renamed) {
                    prefs.setCustomName(app.key, null)
                    rebuild()
                }
            },
        )
    }

    private fun yesNo(value: Boolean) = getString(if (value) R.string.yes else R.string.no)

    private fun iconStyleLabel() = getString(
        when (iconStyle) {
            IconCache.Style.COLOR -> R.string.icons_color
            IconCache.Style.MONO -> R.string.icons_mono
            IconCache.Style.NONE -> R.string.icons_none
        },
    )

    private fun drawerStyleLabel() = getString(if (blocksStyle) R.string.style_blocks else R.string.style_list)

    private fun openLabel() = getString(if (openSideways) R.string.open_side else R.string.open_up)

    private fun swipeDownLabel() =
        getString(if (prefs.swipeDownSearch) R.string.swipe_down_search else R.string.swipe_down_notifications)

    private fun showSettings() {
        homeDrag = HomeDrag.NONE
        val hiddenCount = prefs.hidden.count { byKey.containsKey(it) }
        val items = ArrayList<Sheet.Item>()

        // Aparência
        items += Sheet.Item(getString(R.string.settings_drawer_style), detail = drawerStyleLabel(), keepOpen = true) { detail ->
            blocksStyle = !blocksStyle
            prefs.blocksStyle = blocksStyle
            detail.text = drawerStyleLabel()
            applyDrawerStyle()
        }
        items += Sheet.Item(getString(R.string.settings_icons), detail = iconStyleLabel(), keepOpen = true) { detail ->
            val styles = IconCache.Style.entries
            iconStyle = styles[(iconStyle.ordinal + 1) % styles.size]
            prefs.iconStyle = iconStyle
            detail.text = iconStyleLabel()
            adapter.notifyDataSetChanged()
            renderFavorites()
            loadIconsAsync()
            if (blocksStyle) library.refresh()
        }
        items += Sheet.Item(getString(R.string.settings_glass), detail = yesNo(prefs.glassBlur), keepOpen = true) { detail ->
            prefs.glassBlur = !prefs.glassBlur
            detail.text = yesNo(prefs.glassBlur)
            blurSupported = Glass.blurAvailable(this)
            updateGlassTints()
            backdropRadius = -1
            applyBackdrop(backdropLevel)
        }
        items += Sheet.Item(getString(R.string.settings_home_search), detail = yesNo(prefs.homeSearchPill), keepOpen = true) { detail ->
            prefs.homeSearchPill = !prefs.homeSearchPill
            detail.text = yesNo(prefs.homeSearchPill)
            homeSearch.visibility = if (prefs.homeSearchPill) View.VISIBLE else View.INVISIBLE
        }

        // Gestos
        items += Sheet.Item(getString(R.string.settings_open), detail = openLabel(), group = 1, keepOpen = true) { detail ->
            openSideways = !openSideways
            prefs.openSideways = openSideways
            detail.text = openLabel()
            updateEdge()
            renderFavorites()
        }
        items += Sheet.Item(getString(R.string.settings_swipe_down), detail = swipeDownLabel(), group = 1, keepOpen = true) { detail ->
            prefs.swipeDownSearch = !prefs.swipeDownSearch
            detail.text = swipeDownLabel()
        }
        if (!blocksStyle && !openSideways) {
            items += Sheet.Item(getString(R.string.settings_edge), detail = yesNo(edgeEnabled), group = 1, keepOpen = true) { detail ->
                edgeEnabled = !edgeEnabled
                prefs.edgeScroll = edgeEnabled
                detail.text = yesNo(edgeEnabled)
                updateEdge()
            }
        }
        items += Sheet.Item(getString(R.string.settings_keyboard), detail = yesNo(prefs.autoKeyboard), group = 1, keepOpen = true) { detail ->
            prefs.autoKeyboard = !prefs.autoKeyboard
            detail.text = yesNo(prefs.autoKeyboard)
        }
        items += Sheet.Item(
            getString(R.string.settings_recents),
            detail = getString(if (hasUsageAccess()) R.string.recents_full else R.string.recents_basic),
            group = 1,
        ) { openUsageAccessSettings() }

        // Apps e tela
        items += Sheet.Item(getString(R.string.settings_hidden), detail = hiddenCount.toString(), group = 2) { showHiddenApps() }
        items += Sheet.Item(getString(R.string.settings_add_widget), group = 2) { showWidgetPicker() }
        items += Sheet.Item(getString(R.string.settings_wallpaper), group = 2) {
            safeStart(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), getString(R.string.settings_wallpaper)))
        }
        if (!isDefaultHome()) {
            items += Sheet.Item(getString(R.string.settings_default), group = 2) { requestDefaultHome() }
        }
        items += Sheet.Item(getString(R.string.settings_android), group = 2) { safeStart(Intent(Settings.ACTION_SETTINGS)) }
        sheet.show(getString(R.string.settings_title), items)
    }

    private fun showHiddenApps() {
        val hiddenApps = allApps.filter { it.key in prefs.hidden }
        if (hiddenApps.isEmpty()) {
            toast(getString(R.string.hidden_none))
            return
        }
        val items = hiddenApps.map { app ->
            Sheet.Item(app.label, detail = getString(R.string.unhide)) {
                prefs.hidden = prefs.hidden - app.key
                rebuild()
            }
        }
        sheet.show(getString(R.string.hidden_title), items)
    }

    // ------------------------------------------------------------------ launcher padrão

    private fun isDefaultHome(): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) return rm.isRoleHeld(RoleManager.ROLE_HOME)
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == packageName
    }

    private fun requestDefaultHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME_ROLE)
                    return
                } catch (_: Exception) {
                    // cai para as configurações abaixo
                }
            }
        }
        openHomeSettings()
    }

    private fun openHomeSettings() {
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            safeStart(Intent(Settings.ACTION_SETTINGS))
        }
    }

    // ------------------------------------------------------------------ utilitários

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val MAX_FAVORITES = 8
        private const val HOME_ICON_DP = 28
        private const val LIST_ICON_DP = 26
        private const val SHEET_ICON_DP = 26
        private const val MAX_RECENTS = 8
        private const val RECENTS_WINDOW_MS = 3L * 24 * 60 * 60 * 1000
        private const val REQ_HOME_ROLE = 42
        private const val REQ_BIND_WIDGET = 43
        private const val REQ_CONFIGURE_WIDGET = 44
        private const val WIDGET_HOST_ID = 1024
        private const val WIDGET_MIN_DP = 48
        private const val WIDGET_STEP_DP = 24
        private const val GOOGLE_SEARCH_PACKAGE = "com.google.android.googlequicksearchbox"
        private const val MIN_APPS_FOR_RAIL = 12
        private const val SIDE_FLICK_DP_PER_S = 350
        private const val RECENTLY_ADDED_MS = 14L * 24 * 60 * 60 * 1000
        private const val FOLDER_COLUMNS = 4
        private const val FOLDER_ICON_DP = 56
        private const val FOLDER_BLUR_DP = 14
        private const val BACKDROP_BLUR_DP = 40
        private const val FOLDER_SCRIM_BLUR = 0x8C000000.toInt()
        private const val FOLDER_SCRIM_SOLID = 0xE6000000.toInt()
        /** Largura da faixa na borda direita que começa a rolagem. */
        private const val EDGE_ZONE_DP = 36

        /** Só para testes: substitui a leitura dos apps instalados. */
        internal var testApps: List<RawApp>? = null

        /** Só para testes: troca o widget de verdade por uma view qualquer. */
        internal var testWidgetFactory: ((Int) -> View)? = null

        /** Só para testes: ícones falsos (os apps de teste não têm ícone de verdade). */
        internal var testIcons: ((RawApp) -> android.graphics.drawable.Drawable?)? = null
    }
}
