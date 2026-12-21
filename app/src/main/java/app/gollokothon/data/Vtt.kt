package app.gollokothon.data

/** WebVTT -> Cue list. Also tidies YouTube auto-caption "rolling" duplicates. */
object Vtt {
    private val timing = Regex("""((?:\d+:)?\d{2}:\d{2}\.\d{3})\s*-->\s*((?:\d+:)?\d{2}:\d{2}\.\d{3})""")
    private val tags = Regex("<[^>]+>")

    private fun ms(ts: String): Long {
        val parts = ts.split(':')
        val (h, m, sec) = if (parts.size == 3) Triple(parts[0], parts[1], parts[2]) else Triple("0", parts[0], parts[1])
        val (s, milli) = sec.split('.')
        return h.toLong() * 3_600_000 + m.toLong() * 60_000 + s.toLong() * 1000 + milli.toLong()
    }

    private fun clean(s: String) = tags.replace(s, "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
        .replace('\u00A0', ' ').trim()

    fun parse(text: String): List<Cue> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').lines()
        val out = ArrayList<Cue>()
        var prevLines: List<String> = emptyList()
        var i = 0
        while (i < lines.size) {
            val m = timing.find(lines[i])
            if (m == null) { i++; continue }
            val start = ms(m.groupValues[1]); val end = ms(m.groupValues[2])
            i++
            val body = ArrayList<String>()
            while (i < lines.size && lines[i].isNotBlank()) { clean(lines[i]).takeIf { it.isNotEmpty() }?.let(body::add); i++ }
            if (body.isEmpty()) continue
            // Rolling captions repeat the previous cue's last line as the first line.
            val fresh = if (prevLines.isNotEmpty() && body.first() == prevLines.last()) body.drop(1) else body
            prevLines = body
            if (fresh.isEmpty()) {
                if (out.isNotEmpty()) out[out.lastIndex] = out.last().copy(e = maxOf(out.last().e, end))
                continue
            }
            val t = fresh.joinToString(" ")
            if (out.isNotEmpty() && out.last().t == t) {
                out[out.lastIndex] = out.last().copy(e = maxOf(out.last().e, end))
            } else out += Cue(start, end, t)
        }
        return out.sortedBy { it.s }
    }
}
