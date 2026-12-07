package com.padesco.downloader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

// PDL Kids : espace enfant séparé de l'espace normal.
// Principe de sécurité : un contenu n'est montré comme « validé » que si un parent l'a autorisé (liste blanche).
// Le mode élargi (désactivé par défaut) ajoute des suggestions automatiques, filtrées par mots et
// toujours signalées « non validées » : un filtre automatique ne garantit jamais qu'un contenu est adapté.

// age : plus jeune tranche concernée (0 = 3-6 ans, 1 = 7-10 ans, 2 = 11-14 ans). Un contenu validé dès 7-10 ans n'est pas montré à un enfant de 3-6 ans.
data class KidsItem(val hit: Hit, val category: String, val age: Int)

// kind : "video" (vidéo seulement), "any" (audio ou vidéo), "image" ou "book".
class KidsCategory(
    val id: String,
    val label: String,
    val emoji: String,
    val color: Color,
    val kind: String,
    val sources: List<String>,
    val queries: List<List<String>>
)

object Kids {
    var on by mutableStateOf(false)
    var age by mutableStateOf(0)
    var strict by mutableStateOf(false)
    var items by mutableStateOf<List<KidsItem>>(emptyList())
    var sources by mutableStateOf<Set<String>>(emptySet())
    var words by mutableStateOf<List<String>>(emptyList())
    var watching by mutableStateOf(false)
    var hiddenCategories by mutableStateOf<Set<String>>(emptySet())
    private var plays: Map<String, Int> = emptyMap()

    val ages = listOf("3-6 ans", "7-10 ans", "11-14 ans")

    // Sources proposables en mode élargi (par défaut aucune n'est cochée).
    // Sources actives au départ : l'espace n'est jamais vide. Un parent peut les décocher ou passer en mode strict.
    val defaultSources = setOf(
        "YouTube", "Dailymotion", "PeerTube", "Internet Archive", "Openverse", "Wikimedia", "Podcasts", "NASA", "Gutenberg"
    )

    val allSources = listOf(
        "YouTube", "Dailymotion", "PeerTube", "Internet Archive", "SoundCloud", "Bandcamp",
        "Audius", "Jamendo", "Openverse", "Wikimedia", "Podcasts", "NASA", "Gutenberg"
    )

    val categories = listOf(
        KidsCategory(
            "videos", "Vidéos", "📺", Color(0xFFE5484D), "video",
            listOf("YouTube", "Dailymotion", "PeerTube"),
            listOf(
                listOf("dessin animé maternelle", "histoires animées pour petits"),
                listOf("dessin animé pour enfants", "animation courte pour enfants"),
                listOf("court métrage d'animation", "documentaire jeunesse")
            )
        ),
        KidsCategory(
            "films", "Films et séries", "🍿", Color(0xFFF76808), "video",
            listOf("Internet Archive", "YouTube", "PeerTube"),
            listOf(
                listOf("film d'animation pour enfants", "série animée pour enfants"),
                listOf("film d'aventure famille", "série animée jeunesse"),
                listOf("film jeunesse", "série jeunesse")
            )
        ),
        KidsCategory(
            "shorts", "Shorts", "📱", Color(0xFF8E4EC6), "video",
            listOf("YouTube", "Dailymotion"),
            listOf(
                listOf("comptine courte", "animaux mignons"),
                listOf("bricolage enfant", "expérience facile enfants"),
                listOf("astuce science", "dessin facile")
            )
        ),
        KidsCategory(
            "music", "Musique et comptines", "🎵", Color(0xFF30A46C), "any",
            listOf("YouTube", "SoundCloud", "Jamendo", "Audius", "Openverse", "Internet Archive", "Bandcamp"),
            listOf(
                listOf("comptines pour bébé", "chansons pour enfants"),
                listOf("chansons pour enfants", "musique douce instrumentale"),
                listOf("musique classique", "musique instrumentale pour travailler")
            )
        ),
        KidsCategory(
            "stories", "Histoires et podcasts", "🎧", Color(0xFF0090FF), "any",
            listOf("Podcasts", "Internet Archive"),
            listOf(
                listOf("histoires pour enfants", "contes pour enfants"),
                listOf("podcast enfants", "contes audio"),
                listOf("podcast jeunesse", "podcast sciences enfants")
            )
        ),
        KidsCategory(
            "images", "Images", "🖼️", Color(0xFFD6409F), "image",
            listOf("Openverse"),
            listOf(
                listOf("cute animals illustration", "fairy tale illustration"),
                listOf("nature illustration", "space illustration"),
                listOf("art illustration", "map illustration")
            )
        ),
        KidsCategory(
            "learn", "Éducatif", "🔬", Color(0xFF12A594), "any",
            listOf("NASA", "Wikimedia", "YouTube", "PeerTube", "Dailymotion"),
            listOf(
                listOf("apprendre les couleurs", "apprendre les animaux"),
                listOf("sciences pour enfants", "l'espace pour enfants"),
                listOf("science expliquée", "histoire documentaire jeunesse")
            )
        ),
        KidsCategory(
            "books", "Livres", "📚", Color(0xFFAB6400), "book",
            listOf("Gutenberg"),
            listOf(listOf(""), listOf("fairy"), listOf("adventure"))
        )
    )

    fun category(id: String): KidsCategory = categories.firstOrNull { it.id == id } ?: categories[0]

    // ---------- Filtrage ----------
    private val hosts = listOf("gore", "liveleak", "bestgore", "4chan", "casino", "betting", "poker")
    private val badWords = Regex(
        "\\b(gore|murder|meurtre|suicide|torture|decapitat\\w*|cadavre|corpse|bloody|sanglant|cocaine|heroin|heroine|meth|weed|cannabis|casino|betting|gambling|sex|sexy|naked|fuck|slut|horror|creampie)s?\\b",
        RegexOption.IGNORE_CASE
    )

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun active(context: Context): Boolean = prefs(context).getBoolean("kids", false)

    fun blockedHost(context: Context, host: String): Boolean = active(context) && hosts.any { host.contains(it) }

    fun blockedWords(context: Context, text: String): Boolean =
        active(context) && (badWords.containsMatchIn(text) || words.any { text.contains(it, ignoreCase = true) })

    // Résultat automatique : refusé par le contrôle parental ou par les mots du mode Kids.
    fun blockedHit(context: Context, hit: Hit): Boolean =
        Parental.blockedHit(context, hit.url, hit.title) || blockedWords(context, hit.title + " " + hit.note)

    // Pages web ouvrables en mode Kids : pages légales de PDL et lecture des livres (Gutenberg).
    fun allowsWeb(address: String): Boolean {
        val host = android.net.Uri.parse(address).host?.lowercase() ?: return false
        return host == "dj-padesco-site-officiel.vercel.app" || host == "gutenberg.org" || host.endsWith(".gutenberg.org")
    }

    // ---------- Données ----------
    fun load(context: Context) {
        val saved = prefs(context)
        on = saved.getBoolean("kids", false)
        age = saved.getInt("kidsage", 0).coerceIn(0, 2)
        hiddenCategories = (saved.getString("kidshidden", "") ?: "").split("|").filter { id -> categories.any { it.id == id } }.toSet()
        KidsGames.load(context)
        strict = saved.getBoolean("kidsstrict", false)
        sources = if (saved.contains("kidssources")) {
            (saved.getString("kidssources", "") ?: "").split("|").filter { it in allSources }.toSet()
        } else {
            defaultSources
        }
        words = (saved.getString("kidswords", "") ?: "").split("|").filter { it.isNotBlank() }
        items = try {
            val array = JSONArray(saved.getString("kidsitems", "[]"))
            (0 until array.length()).map { read(array.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
        plays = try {
            val json = JSONObject(saved.getString("kidsplays", "{}"))
            json.keys().asSequence().associateWith { json.optInt(it) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    private fun read(o: JSONObject) = KidsItem(
        Hit(
            o.getString("title"), o.getString("url"), o.optString("note"),
            o.optString("image").ifEmpty { null }, o.optString("embed", o.getString("url")),
            o.optBoolean("audio"), o.optString("source"), o.optLong("views", -1), o.optString("date"), o.optBoolean("watch")
        ),
        o.optString("cat", "videos"),
        o.optInt("age", 0).coerceIn(0, 2)
    )

    private fun write(item: KidsItem) = JSONObject()
        .put("title", item.hit.title).put("url", item.hit.url).put("note", item.hit.note)
        .put("image", item.hit.image ?: "").put("embed", item.hit.embed).put("audio", item.hit.audio)
        .put("source", item.hit.source).put("views", item.hit.views).put("date", item.hit.date)
        .put("watch", item.hit.watch).put("cat", item.category).put("age", item.age)

    private fun saveItems(context: Context) {
        val array = JSONArray()
        items.forEach { array.put(write(it)) }
        prefs(context).edit().putString("kidsitems", array.toString()).apply()
    }

    // ---------- Mode ----------
    // Entrée libre : aucun code n'est demandé pour ouvrir PDL Kids. Le code protège l'espace parent et la sortie.
    fun enable(context: Context): Boolean {
        prefs(context).edit().putBoolean("kids", true).apply()
        watching = false
        on = true
        return true
    }

    // À appeler après vérification du code parental s'il en existe un.
    fun disable(context: Context) {
        prefs(context).edit().putBoolean("kids", false).apply()
        watching = false
        on = false
    }

    // ---------- Réglages parent ----------
    fun setAge(context: Context, value: Int) {
        age = value.coerceIn(0, 2)
        prefs(context).edit().putInt("kidsage", age).apply()
    }

    // Le parent choisit les catégories visibles par l'enfant.
    fun toggleCategory(context: Context, id: String) {
        hiddenCategories = if (id in hiddenCategories) hiddenCategories - id else hiddenCategories + id
        prefs(context).edit().putString("kidshidden", hiddenCategories.joinToString("|")).apply()
    }

    fun setStrict(context: Context, value: Boolean) {
        strict = value
        prefs(context).edit().putBoolean("kidsstrict", value).apply()
    }

    fun toggleSource(context: Context, name: String) {
        sources = if (name in sources) sources - name else sources + name
        prefs(context).edit().putString("kidssources", sources.joinToString("|")).apply()
    }

    fun addWord(context: Context, word: String) {
        val clean = word.trim().lowercase().replace("|", "")
        if (clean.length < 2 || clean in words) return
        words = words + clean
        prefs(context).edit().putString("kidswords", words.joinToString("|")).apply()
    }

    fun removeWord(context: Context, word: String) {
        words = words - word
        prefs(context).edit().putString("kidswords", words.joinToString("|")).apply()
    }

    // ---------- Liste blanche ----------
    fun approved(url: String): Boolean = items.any { it.hit.url == url }

    fun approve(context: Context, hit: Hit, category: String, minAge: Int) {
        val kept = items.filter { it.hit.url != hit.url }
        items = kept + KidsItem(hit, category, minAge.coerceIn(0, 2))
        saveItems(context)
    }

    fun remove(context: Context, url: String) {
        items = items.filter { it.hit.url != url }
        saveItems(context)
    }

    // Contenus validés visibles pour la tranche d'âge de l'enfant.
    fun visible(): List<KidsItem> = items.filter { it.age <= age && it.category !in hiddenCategories }

    fun inCategory(id: String): List<KidsItem> = visible().filter { it.category == id }

    // Recherche dans les contenus validés uniquement.
    fun search(query: String): List<KidsItem> {
        val terms = query.lowercase().split(" ").filter { it.length > 1 }
        if (terms.isEmpty()) return emptyList()
        return visible().filter { item ->
            val text = (item.hit.title + " " + item.hit.note).lowercase()
            terms.all { it in text }
        }
    }

    // ---------- Recommandations ----------
    fun notePlay(context: Context, hit: Hit) {
        plays = plays + (hit.url to ((plays[hit.url] ?: 0) + 1))
        val json = JSONObject()
        plays.forEach { (key, value) -> json.put(key, value) }
        prefs(context).edit().putString("kidsplays", json.toString()).apply()
    }

    // Contenus validés, catégories les plus regardées en premier, une catégorie après l'autre, les moins vus d'abord.
    fun recommend(): List<KidsItem> {
        val groups = visible().groupBy { it.category }.mapValues { entry -> entry.value.sortedBy { plays[it.hit.url] ?: 0 } }
        val order = groups.keys.sortedByDescending { id -> groups.getValue(id).sumOf { plays[it.hit.url] ?: 0 } }
        val out = ArrayList<KidsItem>()
        var round = 0
        while (out.size < 12 && order.any { groups.getValue(it).size > round }) {
            order.forEach { id -> groups.getValue(id).getOrNull(round)?.let { out.add(it) } }
            round += 1
        }
        return out.take(12)
    }

    // « À suivre » en mode Kids : uniquement des contenus validés audio/vidéo.
    fun relatedFor(hit: Hit): List<Hit> {
        val current = items.firstOrNull { it.hit.url == hit.url }?.category
        return visible()
            .filter { it.hit.url != hit.url && it.category != "images" && it.category != "books" }
            .sortedByDescending { if (it.category == current) 1 else 0 }
            .map { it.hit }
            .take(10)
    }
}
