package io.github.heartsantor.mytube.player

import io.github.heartsantor.mytube.model.Chapter

/** This far into a chapter, going back leads to its own start first. */
private const val RESTART_AFTER_MS = 3_000L

/** The chapter one step on or back from [positionMs], or null if there is none. */
internal fun chapterStep(positionMs: Long, chapters: List<Chapter>, forward: Boolean): Chapter? =
    if (forward) chapters.firstOrNull { it.startMs > positionMs } else chapters.lastOrNull { it.startMs <= positionMs - RESTART_AFTER_MS } ?: chapters.firstOrNull()
