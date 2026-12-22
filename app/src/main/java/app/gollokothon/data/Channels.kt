package app.gollokothon.data

/** The two channels the app browses; each gets its own tab. */
enum class Channel(val id: String, val url: String, val title: String, val tabLabel: String) {
    SHORT("short", "https://www.youtube.com/@kollol2.0", "Golpokothon by Kollol 2.0", "Short"),
    LONG("long", "https://www.youtube.com/@kollol", "Golpo Kothon by Kollol", "Long"),
}
