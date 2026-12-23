package app.gollokothon.data

import java.text.Collator
import java.util.Locale

/** One row in a playlist: either a standalone story or a multi-part series that opens into its parts. */
sealed interface StoryItem { val key: String }

data class Single(val video: VideoStub, val title: String, val partTag: String?) : StoryItem {
    override val key get() = "v:${video.id}"
}

data class Part(val video: VideoStub, val index: Int, val total: Int?) {
    /** "পর্ব ১/৬" */
    val label get() = Stories.partLabel(index, total)
}

data class Series(override val key: String, val title: String, val parts: List<Part>) : StoryItem

/**
 * Groups a playlist's videos into stories. Titles of multi-part stories look like
 * "বাড়ি বদলে যায় 1/6 | রমাপদ চৌধুরী | Ramapada Chowdhury | Golpokothon by Kollol": the story title is the
 * first "|" (or spaced "-") separated segment once the numbering is removed. Items come out sorted
 * alphabetically, Bengali included.
 */
object Stories {
    private val FRACTION = Regex("(?<![0-9])([0-9]{1,3})\\s*[/\\u2215\\u2044]\\s*([0-9]{1,3})(?![0-9])")
    private val PART_WORD = Regex(
        "(?i)(?:\\b(?:part|episode|ep|chapter)\\b\\.?\\s*[-:\\u2013]?\\s*([0-9]{1,3})(?![0-9]))" +
            "|(?:(?:পর্ব|ভাগ|খণ্ড|খন্ড|অধ্যায়)\\s*[-:\\u2013]?\\s*([0-9]{1,3})(?![0-9]))"
    )
    private val EMPTY_BRACKETS = Regex("[(\\[{\\uFF08\\u3010]\\s*[)\\]}\\uFF09\\u3011]")
    private val EDGE_JUNK = Regex("^[\\s\\-\\u2013\\u2014:\\uFF1A,.;\\u00B7\\u2022]+|[\\s\\-\\u2013\\u2014:\\uFF1A,.;\\u00B7\\u2022]+$")
    private val SPLIT = Regex("\\s*\\|\\s*|\\s+[\\-\\u2013\\u2014]\\s+")
    private val NOT_KEY = Regex("[^\\p{L}\\p{M}\\p{N}]")

    private val collator: Collator = Collator.getInstance(Locale("bn", "BD")).apply { strength = Collator.SECONDARY }

    /** Alphabetical order that understands Bengali. */
    fun compare(a: String, b: String): Int = collator.compare(a, b)
    fun <T> sortedByName(list: List<T>, name: (T) -> String): List<T> = list.sortedWith { x, y -> compare(name(x), name(y)) }

    fun bn(n: Int): String = buildString { for (c in n.toString()) append(if (c in '0'..'9') '\u09E6' + (c - '0') else c) }

    fun partLabel(index: Int, total: Int?) = if (total != null) "পর্ব ${bn(index)}/${bn(total)}" else "পর্ব ${bn(index)}"

    private data class Parsed(val display: String, val key: String, val index: Int?, val total: Int?)

    private fun norm(s: String) =
        buildString(s.length) { for (c in s) append(if (c in '\u09E6'..'\u09EF') '0' + (c - '\u09E6') else c) }

    private fun clean(s: String) = EDGE_JUNK.replace(s.trim(), "").trim()

    private fun parse(raw: String): Parsed {
        var s = raw
        var index: Int? = null
        var total: Int? = null

        // Digits are matched on an ASCII copy of the same length, then removed from the original text,
        // so Bengali digits that belong to the title ("১৯৭১") are kept as written.
        val f = FRACTION.findAll(norm(s)).firstOrNull {
            val a = it.groupValues[1].toInt(); val b = it.groupValues[2].toInt()
            b >= 2 && a in 1..b
        }
        if (f != null) {
            index = f.groupValues[1].toInt(); total = f.groupValues[2].toInt()
            s = s.removeRange(f.range)
        } else {
            PART_WORD.find(norm(s))?.let { m -> index = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull() }
        }
        for (m in PART_WORD.findAll(norm(s)).toList().asReversed()) s = s.replaceRange(m.range, " ")
        s = EMPTY_BRACKETS.replace(s, " ")

        val segments = SPLIT.split(s).map(::clean).filter { it.isNotEmpty() }
        val display = segments.firstOrNull() ?: clean(raw).ifEmpty { raw }
        val key = NOT_KEY.replace(display.lowercase(), "")
        return Parsed(display, key, index, total)
    }

    /** Story title with the part marker moved to the end in Bengali: "দক্ষিণায়নের দিন (১/৮)". */
    fun displayTitle(raw: String): String {
        val p = parse(raw)
        return when {
            p.index == null -> p.display
            p.total != null -> "${p.display} (${bn(p.index)}/${bn(p.total)})"
            else -> "${p.display} (${bn(p.index)})"
        }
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
                val tag = p.index?.let { partLabel(it, p.total) }
                out += Single(v, p.display, tag)
            }
        }
        return sortedByName(out) { if (it is Series) it.title else (it as Single).title }
    }
}
