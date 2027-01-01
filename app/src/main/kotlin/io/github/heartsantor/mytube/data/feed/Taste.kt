package io.github.heartsantor.mytube.data.feed

import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video

/** A picked topic counts like so many watched videos, so what is really watched can outdo it in time. */
private const val PICKED_COUNTS = 20
private const val FEW_WATCHED = 3

/**
 * Words in titles and channel names that give a topic away, because the lists of YouTube do not tell it.
 * They only steer the order of things, so a wrong guess does no harm.
 */
private val WORDS = mapOf(
    Topic.MUSIC to listOf(
        "music", "song", "songs", "lyrics", "lyric", "lyrical", "remix", "official audio", "feat", "ft", "album", "karaoke",
        "cover", "dj", "lofi", "vevo", "গান", "गाना", "गाने", "música", "musique", "musik", "canción",
    ),
    Topic.GAMING to listOf(
        "gaming", "gameplay", "game", "games", "gamer", "minecraft", "roblox", "fortnite", "gta", "pubg", "bgmi", "free fire",
        "valorant", "walkthrough", "let s play", "playstation", "ps5", "xbox", "nintendo", "esports", "speedrun",
    ),
    Topic.NEWS to listOf(
        "news", "breaking", "headlines", "bbc", "cnn", "reuters", "al jazeera", "খবর", "সংবাদ", "समाचार", "noticias", "nachrichten",
        "actualités",
    ),
    Topic.SPORTS to listOf(
        "sports", "sport", "football", "soccer", "cricket", "highlights", "goals", "nba", "nfl", "ufc", "wwe", "tennis", "olympics",
        "premier league", "champions league", "world cup", "ipl", "formula 1", "f1", "খেলা", "ক্রিকেট", "ফুটবল", "fútbol",
    ),
    Topic.LEARNING to listOf(
        "documentary", "explained", "tutorial", "science", "physics", "chemistry", "biology", "math", "maths", "history of",
        "lecture", "course", "lesson", "learn", "education", "academy", "how to", "ted",
    ),
    Topic.PODCASTS to listOf("podcast", "podcasts", "interview", "talk show"),
)

private val NO_WORD = Regex("[^\\p{L}\\p{M}\\p{N}]+")

private fun topicsOf(video: Video): Set<Topic> {
    val text = " ${"${video.title} ${video.channelName}".lowercase().replace(NO_WORD, " ")} "
    val topics = WORDS.filterValues { words -> words.any { " $it " in text } }.keys
    return if (video.isLive) topics + Topic.LIVE else topics
}

/** The topics somebody has [picked] or [watched] often, the most important one first. */
fun likedTopics(picked: List<Topic>, watched: List<Video>): List<Topic> {
    val counts = watched.flatMap(::topicsOf).groupingBy { it }.eachCount()
    val enough = maxOf(FEW_WATCHED, watched.size / 10)
    return Topic.entries.filter { it in picked || (counts[it] ?: 0) >= enough }
        .sortedByDescending { (counts[it] ?: 0) + if (it in picked) PICKED_COUNTS else 0 }
}

/** For somebody who has not shown any interest. A live stream from anywhere in the world is rarely what one is looking for. */
private val FOR_EVERYBODY = listOf(Topic.MUSIC, Topic.GAMING, Topic.SPORTS, Topic.LEARNING, Topic.NEWS, Topic.PODCASTS)

/**
 * In which order a feed asks the topics for videos; at the end it starts again. Mostly these are the [liked] ones,
 * but every now and then comes one that is new to the person.
 */
fun topicPlan(liked: List<Topic>): List<Topic> {
    val others = FOR_EVERYBODY - liked.toSet()
    if (liked.isEmpty() || others.isEmpty()) return liked + others
    val inTurn = liked.size.coerceAtMost(2)
    val rounds = maxOf(others.size, (liked.size + inTurn - 1) / inTurn)
    return List(rounds) { round -> List(inTurn) { liked[(round * inTurn + it) % liked.size] } + others[round % others.size] }.flatten()
}
