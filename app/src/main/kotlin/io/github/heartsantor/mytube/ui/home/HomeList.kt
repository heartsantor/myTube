package io.github.heartsantor.mytube.ui.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.heartsantor.mytube.R
import io.github.heartsantor.mytube.data.feed.Feeds
import io.github.heartsantor.mytube.data.remote.ResultPage
import io.github.heartsantor.mytube.data.remote.Topic
import io.github.heartsantor.mytube.model.Video
import java.io.Serializable

/** What the pills on Home lead to. Serializable, so that the chosen one is still known after the system has ended the app. */
sealed interface HomeList : Serializable {
    data object All : HomeList
    data class About(val topic: Topic) : HomeList

    /** A topic in the person's own words. */
    data class Own(val words: String) : HomeList
    data object Recent : HomeList
    data object NewToYou : HomeList
}

/** All pills from left to right. */
fun homeLists(own: List<String>, liked: List<Topic>): List<HomeList> =
    listOf(HomeList.All) + topicLists(own, liked) + HomeList.Recent + HomeList.NewToYou

/** What the person has written comes first, then what they [liked]. */
fun topicLists(own: List<String>, liked: List<Topic>): List<HomeList> = own.map(HomeList::Own) + inOrder(liked).map(HomeList::About)

suspend fun Feeds.firstPage(list: HomeList): ResultPage<Video> = when (list) {
    HomeList.All -> forYou().page()
    is HomeList.Own -> topic(list.words)
    is HomeList.About -> topic(list.topic)
    HomeList.Recent -> recentlyUploaded().page()
    HomeList.NewToYou -> newToYou().page()
}

/** All topics, and first those that the person [liked]. */
fun inOrder(liked: List<Topic>): List<Topic> = (liked + Topic.entries).distinct()

fun List<String>.hasTopic(words: String) = any { it.equals(words, ignoreCase = true) }

fun List<String>.withTopic(words: String) = if (hasTopic(words)) this else this + words

fun List<String>.withoutTopic(words: String) = filterNot { it.equals(words, ignoreCase = true) }

@Composable
fun HomeList.label(): String = when (this) {
    HomeList.All -> stringResource(R.string.filter_all)
    is HomeList.Own -> words
    is HomeList.About -> stringResource(topic.label)
    HomeList.Recent -> stringResource(R.string.home_recent)
    HomeList.NewToYou -> stringResource(R.string.home_new_to_you)
}

val Topic.label: Int
    @StringRes get() = when (this) {
        Topic.MUSIC -> R.string.home_topic_music
        Topic.GAMING -> R.string.home_topic_gaming
        Topic.NEWS -> R.string.home_topic_news
        Topic.LIVE -> R.string.tab_live
        Topic.SPORTS -> R.string.home_topic_sports
        Topic.LEARNING -> R.string.home_topic_learning
        Topic.PODCASTS -> R.string.home_topic_podcasts
    }
