package app.kino.server

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object Subtitles {
    /** Subtitle files next to a video: "Film.srt", "Film.de.srt", "Film.en.forced.srt". */
    fun matching(video: String, siblings: List<Entry>): List<Entry> {
        val stem = video.substringBeforeLast('.').lowercase()
        return siblings.filter {
            if (it.isDir || !Types.isSubtitle(it.name)) return@filter false
            val s = it.name.substringBeforeLast('.').lowercase()
            s == stem || s.startsWith("$stem.") || s.startsWith("$stem-") || s.startsWith("${stem}_")
        }.sortedWith(compareBy(NaturalOrder) { it.name })
    }

    /** Language code from the file name, or null. */
    fun language(video: String, subtitle: String): String? {
        val rest = subtitle.substringBeforeLast('.').drop(video.substringBeforeLast('.').length).lowercase()
        for (t in rest.split('.', '-', '_', ' ')) when (t) {
            "de", "ger", "deu", "german", "deutsch" -> return "de"
            "en", "eng", "english", "englisch" -> return "en"
            "fr", "fra", "fre" -> return "fr"
            "es", "spa" -> return "es"
            "it", "ita" -> return "it"
            "tr", "tur" -> return "tr"
            "ar", "ara" -> return "ar"
            "ru", "rus" -> return "ru"
            "pl", "pol" -> return "pl"
        }
        return null
    }

    fun decodeText(data: ByteArray): String {
        fun bom(vararg b: Int) = data.size >= b.size && b.indices.all { data[it] == b[it].toByte() }
        if (bom(0xEF, 0xBB, 0xBF)) return String(data, 3, data.size - 3, Charsets.UTF_8)
        if (bom(0xFF, 0xFE)) return String(data, 2, data.size - 2, Charsets.UTF_16LE)
        if (bom(0xFE, 0xFF)) return String(data, 2, data.size - 2, Charsets.UTF_16BE)
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            // Older German subtitle files are usually Windows-1252; as UTF-8 their umlauts would break.
            String(data, Charset.forName("windows-1252"))
        }
    }

    fun toVtt(name: String, data: ByteArray): String {
        val text = decodeText(data).replace("\r\n", "\n").replace('\r', '\n')
        return when (Types.ext(name)) {
            "vtt" -> text
            "ass", "ssa" -> assToVtt(text)
            else -> srtToVtt(text)
        }
    }

    private val srtTime =
        Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3}).*""")

    private fun srtToVtt(text: String): String {
        val out = StringBuilder("WEBVTT\n\n")
        for (line in text.split('\n')) {
            val m = srtTime.matchEntire(line.trim())
            if (m != null) {
                val g = m.groupValues
                fun t(i: Int) = "${g[i].padStart(2, '0')}:${g[i + 1]}:${g[i + 2]}.${g[i + 3].padEnd(3, '0')}"
                out.append(t(1)).append(" --> ").append(t(5)).append('\n')
            } else {
                out.append(line.replace("-->", "→").replace(Regex("""\{\\[^}]*\}|</?font[^>]*>"""), "")).append('\n')
            }
        }
        return out.toString()
    }

    private fun assToVtt(text: String): String {
        val out = StringBuilder("WEBVTT\n\n")
        var format = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
        var events = false
        fun time(t: String): String? {
            val m = Regex("""(\d+):(\d{2}):(\d{2})[.:](\d{2})""").matchEntire(t.trim()) ?: return null
            val (h, min, s, c) = m.destructured
            return "${h.padStart(2, '0')}:$min:$s.${c}0"
        }
        val cues = mutableListOf<String>()
        for (line in text.split('\n')) {
            if (line.startsWith("[")) events = line.trim().equals("[Events]", true)
            if (!events) continue
            if (line.startsWith("Format:")) format = line.substringAfter(':').split(',').map { it.trim().lowercase() }
            if (!line.startsWith("Dialogue:")) continue
            val f = line.substringAfter(':').split(",", limit = format.size)
            fun get(n: String) = f.getOrNull(format.indexOf(n))
            val start = get("start")?.let(::time) ?: continue
            val end = get("end")?.let(::time) ?: continue
            val body = get("text").orEmpty().replace(Regex("""\{[^}]*\}"""), "")
                .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ").trim()
            if (body.isNotEmpty()) cues += "$start --> $end\n${body.replace("-->", "→")}\n\n"
        }
        cues.sorted().forEach { out.append(it) }
        return out.toString()
    }
}
