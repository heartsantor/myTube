package io.github.heartsantor.mytube.data.remote

/** YouTube's playlist of the 100 music videos that are watched most, the same in every country. */
const val MUSIC_CHART = "PL4fGSI1pDJn5kI81J1fYWK5eZRl1zJ5kM"

/**
 * Subjects for somebody without any history. YouTube has no common trending page any more, only
 * these pages, and some of them are empty in some countries. [query] then fills the gap, and it
 * also continues the list where the page ends.
 */
enum class Topic(
    internal val query: String,
    internal val browseId: String? = null,
    internal val params: String? = null,
    internal val options: SearchOptions = SearchOptions(SearchType.VIDEOS),
) {
    /** YouTube's music page only has playlists. This is its chart of music videos, which is the same everywhere. */
    MUSIC("official music video", "VL$MUSIC_CHART"),
    GAMING("gaming", "UCOpNcN46UbXVtpKMrmU4Abg", "Egh0cmVuZGluZw%3D%3D"),
    NEWS("news today", "UCYfdidRxbB8Qhf0Nx7ioOYw", options = SearchOptions(SearchType.VIDEOS, SearchDate.THIS_WEEK)),
    LIVE(
        "live", "UC4R8DWoMoI7CAwX8_LjQHig", "EgdsaXZldGFikgEDCKEK",
        SearchOptions(SearchType.VIDEOS, features = setOf(SearchFeature.LIVE)),
    ),
    SPORTS("sports highlights", "UCEgdi0XIXXZ-qJOFPf4JSKw", options = SearchOptions(SearchType.VIDEOS, SearchDate.THIS_MONTH)),
    LEARNING("documentary", "UCtFRv9O2AHqOZjjynzrv-xg"),
    PODCASTS("podcast", options = SearchOptions(SearchType.VIDEOS, SearchDate.THIS_MONTH, SearchDuration.LONG)),
}
