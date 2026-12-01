package news.piaz.shared

/**
 * The built-in live lineup now lives in app-config.json (groups, defaults, blocklist), so channels can change
 * without an app update. This file only keeps the names suggested in the F-Droid build's stream search.
 */
object LiveChannels {
    val builtIn: List<LiveChannel> get() = Config.current.liveChannels

    /** Streams suggested before anyone types in the F-Droid build's iptv-org search. Blocked names are filtered out. */
    val suggested = listOf(
        "Al Jazeera", "Al Mayadeen", "CGTN", "TRT World", "teleSUR", "France 24", "DW", "Euronews",
        "IRINN", "Al Arabiya", "Sky News Arabia", "NHK World", "Al Araby",
    )
}
