package com.lista.launcher

import android.content.Context

/** Preferências do launcher: favoritos (em ordem), apps ocultos, nomes personalizados. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("lista", Context.MODE_PRIVATE)
    private val names = context.getSharedPreferences("lista_names", Context.MODE_PRIVATE)

    var favorites: List<String>
        get() = sp.getString(KEY_FAVORITES, "").orEmpty().split('\n').filter { it.isNotEmpty() }
        set(value) = sp.edit().putString(KEY_FAVORITES, value.joinToString("\n")).apply()

    var hidden: Set<String>
        get() = sp.getStringSet(KEY_HIDDEN, null)?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet(KEY_HIDDEN, HashSet(value)).apply()

    var autoKeyboard: Boolean
        get() = sp.getBoolean(KEY_AUTO_KEYBOARD, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_KEYBOARD, value).apply()

    var edgeScroll: Boolean
        get() = sp.getBoolean(KEY_EDGE_SCROLL, true)
        set(value) = sp.edit().putBoolean(KEY_EDGE_SCROLL, value).apply()

    /** Arrastar para baixo na tela inicial abre a busca (true) ou as notificações (false). */
    var swipeDownSearch: Boolean
        get() = sp.getBoolean(KEY_SWIPE_DOWN_SEARCH, true)
        set(value) = sp.edit().putBoolean(KEY_SWIPE_DOWN_SEARCH, value).apply()

    var iconStyle: IconCache.Style
        get() = IconCache.Style.entries.getOrElse(sp.getInt(KEY_ICON_STYLE, 0)) { IconCache.Style.COLOR }
        set(value) = sp.edit().putInt(KEY_ICON_STYLE, value.ordinal).apply()

    /** Widgets da tela inicial, em ordem: id do widget -> altura em dp (0 = padrão do widget). */
    var widgets: List<Pair<Int, Int>>
        get() = sp.getString(KEY_WIDGETS, "").orEmpty().split('\n').mapNotNull { line ->
            val parts = line.split(':')
            val id = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            id to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        }
        set(value) = sp.edit().putString(KEY_WIDGETS, value.joinToString("\n") { "${it.first}:${it.second}" }).apply()

    /** Gaveta em caixas por categoria, estilo iPhone (true) ou em lista (false). */
    var blocksStyle: Boolean
        get() = sp.getBoolean(KEY_BLOCKS, true)
        set(value) = sp.edit().putBoolean(KEY_BLOCKS, value).apply()

    /** Abrir a gaveta deslizando para o lado (true) ou arrastando para cima (false). */
    var openSideways: Boolean
        get() = sp.getBoolean(KEY_OPEN_SIDEWAYS, true)
        set(value) = sp.edit().putBoolean(KEY_OPEN_SIDEWAYS, value).apply()

    /** Desfoque do "Liquid Glass" (o sistema também precisa permitir). */
    var glassBlur: Boolean
        get() = sp.getBoolean(KEY_GLASS_BLUR, true)
        set(value) = sp.edit().putBoolean(KEY_GLASS_BLUR, value).apply()

    /** Botão "Pesquisar" de vidro na parte de baixo da tela inicial. */
    var homeSearchPill: Boolean
        get() = sp.getBoolean(KEY_HOME_SEARCH, true)
        set(value) = sp.edit().putBoolean(KEY_HOME_SEARCH, value).apply()

    var initialized: Boolean
        get() = sp.getBoolean(KEY_INITIALIZED, false)
        set(value) = sp.edit().putBoolean(KEY_INITIALIZED, value).apply()

    /** Últimos apps abertos pelo Lista (chave do app -> horário), mais recente primeiro. */
    fun launchHistory(): List<Pair<String, Long>> =
        sp.getString(KEY_HISTORY, "").orEmpty().split('\n').mapNotNull { line ->
            val i = line.lastIndexOf('|')
            if (i <= 0) null else line.substring(i + 1).toLongOrNull()?.let { line.substring(0, i) to it }
        }

    fun recordLaunch(key: String, time: Long) {
        val list = listOf(key to time) + launchHistory().filter { it.first != key }
        sp.edit().putString(KEY_HISTORY, list.take(MAX_HISTORY).joinToString("\n") { "${it.first}|${it.second}" }).apply()
    }

    fun customNames(): Map<String, String> =
        names.all.entries.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun setCustomName(key: String, name: String?) {
        val editor = names.edit()
        if (name.isNullOrBlank()) editor.remove(key) else editor.putString(key, name)
        editor.apply()
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_HIDDEN = "hidden"
        const val KEY_AUTO_KEYBOARD = "auto_keyboard"
        const val KEY_INITIALIZED = "initialized"
        const val KEY_EDGE_SCROLL = "edge_scroll"
        const val KEY_SWIPE_DOWN_SEARCH = "swipe_down_search"
        const val KEY_HISTORY = "launch_history"
        const val KEY_ICON_STYLE = "icon_style"
        const val KEY_WIDGETS = "widgets"
        const val KEY_BLOCKS = "drawer_blocks"
        const val KEY_OPEN_SIDEWAYS = "open_sideways"
        const val KEY_GLASS_BLUR = "glass_blur"
        const val KEY_HOME_SEARCH = "home_search"
        const val MAX_HISTORY = 20
    }
}
