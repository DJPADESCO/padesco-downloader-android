package com.padesco.downloader

import android.content.Context
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

// Récupération des contenus de PDL Kids. Réutilise les sources existantes de PDL (Finder, Tube, Extra, Sources)
// et ajoute deux sources propres à Kids : livres (Project Gutenberg, rayon « children ») et images (Openverse, illustrations).
object KidsFeed {
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun json(address: String, source: String) = JSONObject(Sources.get(address, source, 10000, 20000))

    // Livres du domaine public classés « children » par Project Gutenberg (API Gutendex).
    fun books(query: String): List<Hit> {
        val search = if (query.isBlank()) "" else "&search=" + encode(query)
        val results = json("https://gutendex.com/books/?topic=children&languages=fr,en$search", "Gutenberg").optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val book = results.getJSONObject(index)
            val formats = book.optJSONObject("formats") ?: return@mapNotNull null
            val page = formats.keys().asSequence().firstOrNull { it.startsWith("text/html") }?.let { formats.optString(it) }
            if (page.isNullOrEmpty()) return@mapNotNull null
            val address = page.replace("http://", "https://")
            val author = book.optJSONArray("authors")?.optJSONObject(0)?.optString("name").orEmpty()
            Hit(
                book.optString("title").ifEmpty { "Sans titre" },
                address,
                listOf("Gutenberg", author).filter { it.isNotEmpty() }.joinToString(" · "),
                formats.optString("image/jpeg").ifEmpty { null },
                address,
                false,
                "Gutenberg"
            )
        }
    }

    // Illustrations sous licence ouverte, sans contenu pour adultes (mature=false).
    fun images(query: String): List<Hit> {
        val results = json("https://api.openverse.org/v1/images/?q=${encode(query)}&page_size=20&category=illustration&mature=false", "Openverse").optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.getJSONObject(index)
            val address = item.optString("url").replace("http://", "https://")
            if (!address.startsWith("https://")) return@mapNotNull null
            Hit(
                item.optString("title").ifEmpty { "Illustration" },
                address,
                listOf("Openverse", item.optString("license").uppercase(), item.optString("creator")).filter { it.isNotEmpty() }.joinToString(" · "),
                item.optString("thumbnail").ifEmpty { null } ?: address,
                address,
                false,
                "Openverse"
            )
        }
    }

    private fun fetch(source: String, category: KidsCategory, query: String): List<Hit> {
        val list = when (source) {
            "Gutenberg" -> books(query)
            "Openverse" -> if (category.kind == "image") images(query) else Extra.openverse(query, true)
            "YouTube" -> if (category.id == "shorts") Tube.search("YouTube", query, 60L) else Tube.search("YouTube", query)
            else -> {
                val search = Finder.sources.firstOrNull { it.first == source }?.second ?: return emptyList()
                search(query)
            }
        }
        return if (category.kind == "video") list.filter { !it.audio } else list
    }

    // Charge des contenus d'une catégorie. Les sources lentes ou en panne n'empêchent pas les autres de répondre.
    // Retourne les contenus (déjà filtrés par le contrôle parental et le mode Kids) et une note sur les sources indisponibles.
    suspend fun load(context: Context, category: KidsCategory, age: Int, typed: String, names: Collection<String>): Pair<List<Hit>, String> {
        val query = typed.trim().ifEmpty { category.queries[age.coerceIn(0, 2)].first() }
        val wanted = names.filter { it in category.sources }
        val active = wanted.filter { !Sources.disabled(it) }
        val found = LinkedHashMap<String, List<Hit>>()
        val failed = LinkedHashMap<String, String>()
        coroutineScope {
            active.map { name ->
                async(Dispatchers.IO) {
                    try {
                        val list = fetch(name, category, query)
                        synchronized(found) { found[name] = list }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        synchronized(failed) { failed[name] = Sources.reason(e) }
                    } catch (e: LinkageError) {
                        synchronized(failed) { failed[name] = "erreur" }
                    }
                }
            }.awaitAll()
        }
        // Une source après l'autre, un résultat chacune à tour de rôle.
        val lists = active.mapNotNull { found[it] }
        val mixed = ArrayList<Hit>()
        var round = 0
        while (lists.any { it.size > round }) {
            lists.forEach { list -> list.getOrNull(round)?.let { mixed.add(it) } }
            round += 1
        }
        val safe = mixed.distinctBy { it.url }.filter { !Kids.blockedHit(context, it) }
        return safe to Sources.summary(failed, wanted.filter { Sources.disabled(it) })
    }
}
