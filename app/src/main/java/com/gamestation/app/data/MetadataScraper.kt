package com.gamestation.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Busca capa e descrição na internet, sem precisar de chave de API:
 *  - Capa: libretro-thumbnails (nome do arquivo igual ao padrão No-Intro) e, se falhar, imagem da Wikipédia
 *  - Descrição: Wikipédia em português (e em inglês, se não achar)
 */
object MetadataScraper {
    private const val UA = "GameStation/0.3 (app pessoal para Android TV)"

    class Result(val cover: ByteArray?, val description: String?)

    suspend fun fetch(game: Game): Result = withContext(Dispatchers.IO) {
        var cover: ByteArray? = null
        var description: String? = null
        var wikiImage: String? = null

        if (game.description.isBlank() || game.coverPath == null) {
            val clean = cleanTitle(game)
            val found = wikipedia("pt", clean, "jogo eletrônico", "jogo") ?: wikipedia("en", clean, "video game", "game")
            description = found?.first
            wikiImage = found?.second
        }
        if (game.coverPath == null) {
            cover = libretroCover(game) ?: wikiImage?.let { get(it) }
        }
        Result(cover, if (game.description.isBlank()) description else null)
    }

    private fun cleanTitle(game: Game): String =
        game.name
            .replace('_', ' ')
            .replace(Regex("\\(.*?\\)|\\[.*?\\]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun libretroCover(game: Game): ByteArray? {
        val system = when (game.console) {
            GameConsole.SNES -> "Nintendo - Super Nintendo Entertainment System"
            GameConsole.MEGA_DRIVE -> "Sega - Mega Drive - Genesis"
            GameConsole.PSP -> "Sony - PlayStation Portable"
            GameConsole.PS1 -> "Sony - PlayStation"
        }
        val name = game.name
            .replace('_', ' ')
            .replace(Regex("[&*/:`<>?\\\\|]"), "_")
        return get("https://thumbnails.libretro.com/${enc(system)}/Named_Boxarts/${enc(name)}.png")
    }

    /** Devolve (descrição, url da imagem) ou null se não achar um artigo de jogo parecido. */
    private fun wikipedia(lang: String, title: String, suffix: String, keyword: String): Pair<String?, String?>? {
        if (title.isBlank()) return null
        val url = "https://$lang.wikipedia.org/w/api.php?action=query&format=json&generator=search" +
            "&gsrsearch=${enc("$title $suffix")}&gsrlimit=1&prop=extracts%7Cpageimages" +
            "&exintro=1&explaintext=1&exsentences=3&piprop=thumbnail&pithumbsize=500&redirects=1"
        val body = get(url)?.toString(Charsets.UTF_8) ?: return null
        return runCatching {
            val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return null
            val page = pages.optJSONObject(pages.keys().next()) ?: return null
            val extract = page.optString("extract").trim()
            val pageTitle = page.optString("title").lowercase()
            val words = title.lowercase().split(' ').filter { it.length > 2 }
            val looksRight = extract.length > 40 &&
                extract.contains(keyword, ignoreCase = true) &&
                words.any { pageTitle.contains(it) }
            if (!looksRight) return null
            Pair(extract, page.optJSONObject("thumbnail")?.optString("source")?.ifBlank { null })
        }.getOrNull()
    }

    private fun get(url: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", UA)
                connectTimeout = 8000
                readTimeout = 12000
            }
            if (conn.responseCode == 200) conn.inputStream.use { it.readBytes() } else null
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
