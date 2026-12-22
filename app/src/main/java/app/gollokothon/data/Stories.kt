package app.gollokothon.data

/** One row in a playlist: either a standalone story or a multi-part series that opens into its parts. */
sealed interface StoryItem { val key: String }

data class Single(val video: VideoStub, val title: String, val partTag: String?) : StoryItem {
    override val key get() = "v:${video.id}"
}

data class Part(val video: VideoStub, val index: Int, val total: Int?) {
    val label get() = if (total != null) "Part $index/$total" else "Part $index"
}

data class Series(override val key: String, val title: String, val parts: List<Part>) : StoryItem

/**
 * Groups a playlist's videos into stories. Titles of multi-part stories carry "3/13" style numbering
 * (ASCII or Bengali digits) and/or "Part 3" / "পর্ব ৩" words; everything else is a standalone story.
 * The story title is the first "|"-separated segment of the title once the numbering is removed.
 */
object Stories {
    private val FRACTION = Regex("(?<![0-9])([0-9]{1,3})\\s*[/\\u2215\\u2044]\\s*([0-9]{1,3})(?![0-9])")
    private val PART_WORD = Regex(
        "(?i)(?:\\b(?:part|episode|ep|chapter)\\b\\.?\\s*[-:\\u2013]?\\s*([0-9]{1,3})(?![0-9]))" +
            "|(?:(?:পর্ব|ভাগ|খণ্ড|খন্ড|অধ্যায়)\\s*[-:\\u2013]?\\s*([0-9]{1,3})(?![0-9]))"
    )
    private val EMPTY_BRACKETS = Regex("[(\\[{\\uFF08\\u3010]\\s*[)\\]}\\uFF09\\u3011]")
    private val EDGE_JUNK = Regex("^[\\s\\-\\u2013\\u2014:\\uFF1A,.;\\u00B7\\u2022(\\[{]+|[\\s\\-\\u2013\\u2014:\\uFF1A,.;\\u00B7\\u2022)\\]}]+$")
    private val NOT_KEY = Regex("[^\\p{L}\\p{M}\\p{N}]")

    private data class Parsed(val display: String, val key: String, val index: Int?, val total: Int?)

    private fun asciiDigits(s: String) =
        buildString(s.length) { for (c in s) append(if (c in '\u09E6'..'\u09EF') '0' + (c - '\u09E6') else c) }

    private fun clean(s: String) = EDGE_JUNK.replace(s.trim(), "").trim()

    private fun parse(raw: String): Parsed {
        var s = asciiDigits(raw)
        var index: Int? = null
        var total: Int? = null

        val f = FRACTION.findAll(s).firstOrNull {
            val a = it.groupValues[1].toInt(); val b = it.groupValues[2].toInt()
            b >= 2 && a in 1..b
        }
        if (f != null) {
            index = f.groupValues[1].toInt(); total = f.groupValues[2].toInt()
            s = s.removeRange(f.range)
        } else {
            PART_WORD.find(s)?.let { m ->
                index = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()
            }
        }
        s = PART_WORD.replace(s, " ")
        s = EMPTY_BRACKETS.replace(s, " ")

        val segments = s.split('|').map(::clean).filter { it.isNotEmpty() }
        val display = segments.firstOrNull() ?: clean(raw).ifEmpty { raw }
        val key = NOT_KEY.replace(display.lowercase(), "")
        return Parsed(display, key, index, total)
    }

    fun group(videos: List<VideoStub>): List<StoryItem> {
        val parsed = videos.map { it to parse(it.title) }

        val byKey = LinkedHashMap<String, MutableList<Pair<VideoStub, Parsed>>>()
        for ((v, p) in parsed) if (p.index != null && p.key.isNotEmpty()) byKey.getOrPut(p.key) { mutableListOf() } += v to p

        val out = ArrayList<StoryItem>()
        val emitted = HashSet<String>()
        for ((v, p) in parsed) {
            val members = if (p.index != null && p.key.isNotEmpty()) byKey[p.key] else null
            if (members != null && members.size >= 2) {
                if (!emitted.add(p.key)) continue
                val total = members.mapNotNull { it.second.total }.maxOrNull()
                val parts = members.sortedBy { it.second.index }
                    .map { Part(it.first, it.second.index!!, it.second.total ?: total) }
                out += Series("s:${p.key}", members.first().second.display, parts)
            } else {
                val tag = p.index?.let { i -> if (p.total != null) "Part $i/${p.total}" else "Part $i" }
                out += Single(v, p.display, tag)
            }
        }
        return out
    }
}
