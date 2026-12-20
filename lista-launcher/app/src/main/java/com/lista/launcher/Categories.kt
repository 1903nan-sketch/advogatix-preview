package com.lista.launcher

import android.content.pm.ApplicationInfo

/** Categorias da Biblioteca de Apps (como no iPhone). A ordem aqui é a de desempate. */
enum class Category(val labelRes: Int) {
    SOCIAL(R.string.cat_social),
    ENTERTAINMENT(R.string.cat_entertainment),
    CREATIVITY(R.string.cat_creativity),
    PRODUCTIVITY(R.string.cat_productivity),
    SHOPPING(R.string.cat_shopping),
    TRAVEL(R.string.cat_travel),
    INFO(R.string.cat_info),
    HEALTH(R.string.cat_health),
    EDUCATION(R.string.cat_education),
    GAMES(R.string.cat_games),
    UTILITIES(R.string.cat_utilities),
    OTHER(R.string.cat_other),
}

/**
 * Descobre a categoria de um app. Usa a categoria que o próprio app declara ao Android
 * quando existe; senão, palavras do nome do pacote e do nome do app.
 */
object Categorizer {

    // Verificadas nesta ordem: a primeira que bater vence (ex.: "Google Maps" é Viagens, não Utilitários).
    private val keywords: List<Pair<Category, List<String>>> = listOf(
        Category.GAMES to listOf(
            "game", "games", "jogo", "jogos", "roblox", "minecraft", "freefire", "garena", "supercell",
            "pubg", "candycrush", "king", "clashofclans", "subwaysurfers", "fortnite", "ludo", "chess", "xadrez",
        ),
        Category.SOCIAL to listOf(
            "whatsapp", "instagram", "facebook", "katana", "orca", "messenger", "telegram", "tiktok", "musically",
            "twitter", "x", "snapchat", "discord", "linkedin", "pinterest", "reddit", "threads", "kwai", "signal",
            "mensagens", "messages", "messaging", "mms", "sms", "telefone", "phone", "dialer", "contatos",
            "contacts", "bereal", "tinder", "bumble",
        ),
        Category.ENTERTAINMENT to listOf(
            "netflix", "youtube", "primevideo", "avod", "disney", "hbo", "hbomax", "globoplay", "twitch", "spotify",
            "deezer", "music", "musica", "podcast", "podcasts", "crunchyroll", "pluto", "paramount", "starplus",
            "soundcloud", "tidal", "shazam", "palcomp3", "mubi", "vix",
        ),
        Category.CREATIVITY to listOf(
            "camera", "photos", "fotos", "gallery", "galeria", "capcut", "canva", "lightroom", "picsart",
            "snapseed", "inshot", "vsco", "editor", "remini", "facetune",
        ),
        Category.PRODUCTIVITY to listOf(
            "gmail", "email", "mail", "outlook", "drive", "docs", "sheets", "slides", "office", "word", "excel",
            "powerpoint", "notion", "calendar", "agenda", "keep", "notes", "notas", "zoom", "teams", "meet",
            "slack", "trello", "onedrive", "dropbox", "adobe", "acrobat", "scanner",
            "nubank", "bank", "banco", "itau", "bradesco", "santander", "caixa", "bb", "inter", "picpay",
            "mercadopago", "c6bank", "pagbank", "pagseguro", "next", "sicoob", "sicredi", "neon", "binance",
            "nuinvest", "xp", "rico", "wallet", "carteira", "serasa", "govbr", "receita", "fgts",
        ),
        Category.SHOPPING to listOf(
            "amazon", "mshop", "shopee", "mercadolivre", "mercadolibre", "aliexpress", "shein", "magalu",
            "luizalabs", "americanas", "casasbahia", "ifood", "rappi", "zedelivery", "mcdonalds", "burgerking",
            "olx", "enjoei", "temu", "kabum", "netshoes", "centauro", "renner", "riachuelo", "carrefour", "assai",
        ),
        Category.TRAVEL to listOf(
            "uber", "ubercab", "99", "taxis99", "waze", "maps", "airbnb", "booking", "decolar", "latam", "gol",
            "azul", "moovit", "cabify", "indriver", "blablacar", "tripadvisor", "trivago", "maxmilhas",
        ),
        Category.INFO to listOf(
            "news", "noticias", "g1", "globo", "uol", "kindle", "books", "livros", "wikipedia", "medium",
            "weather", "clima", "tempo", "estadao", "folha", "bible", "biblia",
        ),
        Category.HEALTH to listOf(
            "health", "saude", "fit", "fitness", "strava", "fitbit", "nike", "sleep", "calm", "headspace",
            "drogasil", "raia", "samsunghealth", "gympass", "wellhub",
        ),
        Category.EDUCATION to listOf(
            "duolingo", "classroom", "khan", "brainly", "udemy", "coursera", "edu", "escola", "photomath",
            "quizlet", "babbel", "alura",
        ),
        Category.UTILITIES to listOf(
            "settings", "configuracoes", "calculator", "calculadora", "clock", "relogio", "files", "arquivos",
            "myfiles", "chrome", "browser", "sbrowser", "firefox", "opera", "edge", "vending", "playstore",
            "galaxystore", "translate", "tradutor", "lens", "google", "authenticator", "vpn", "recorder",
            "gravador", "flashlight", "lanterna", "compass", "bussola", "smartthings", "members", "wearable",
        ),
    )

    private val nonWord = Regex("[^a-z0-9]+")

    fun of(app: RawApp): Category {
        fromSystem(app.category)?.let { return it }
        val label = AppSearch.normalize(app.label)
        val tokens = HashSet<String>()
        tokens += app.packageName.lowercase().split('.', '_').filter { it.isNotEmpty() }
        tokens += label.split(nonWord).filter { it.isNotEmpty() }
        tokens += label.replace(nonWord, "") // "Mercado Livre" -> "mercadolivre"
        for ((category, words) in keywords) {
            for (kw in words) {
                // Palavras curtas só valem inteiras ("inter" não pode pegar "internet").
                if (tokens.any { it == kw || (kw.length >= 6 && it.startsWith(kw)) }) return category
            }
        }
        return if (app.isSystem) Category.UTILITIES else Category.OTHER
    }

    private fun fromSystem(category: Int): Category? = when (category) {
        ApplicationInfo.CATEGORY_GAME -> Category.GAMES
        ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> Category.ENTERTAINMENT
        ApplicationInfo.CATEGORY_IMAGE -> Category.CREATIVITY
        ApplicationInfo.CATEGORY_SOCIAL -> Category.SOCIAL
        ApplicationInfo.CATEGORY_NEWS -> Category.INFO
        ApplicationInfo.CATEGORY_MAPS -> Category.TRAVEL
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> Category.PRODUCTIVITY
        8 -> Category.UTILITIES // CATEGORY_ACCESSIBILITY (Android 12+)
        else -> null
    }
}
