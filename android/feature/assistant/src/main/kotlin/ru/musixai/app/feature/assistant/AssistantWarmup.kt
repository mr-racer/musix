package ru.musixai.app.feature.assistant

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ru.musixai.app.core.data.AssistantFront
import ru.musixai.app.core.data.AssistantFrontRepository
import ru.musixai.app.core.data.FrontIcon
import ru.musixai.app.core.data.FrontMoment
import ru.musixai.app.core.data.HomeRepository
import ru.musixai.app.core.data.QuizRepository
import ru.musixai.app.core.data.quietly
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * The assistant's page ahead of its tab (the owner, 2026-12-31: opening it took three or four seconds).
 * While the app is in front, the page of the moment — its requests, its cards, the day's game and their
 * pictures — is fetched in the background: when the app comes up, when the sky changes, when the part of
 * the day turns. No model is asked for it, and a page younger than half an hour is not asked for again.
 */
@Singleton
class AssistantWarmup @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val fronts: AssistantFrontRepository,
    private val quiz: QuizRepository,
    private val home: HomeRepository,
) {
    /** Runs until it is cancelled. The sky comes with the home, so the home's own requests go first. */
    suspend fun follow() = home.home.map { it.weather?.kind.orEmpty() }.distinctUntilChanged().collectLatest { sky ->
        delay(SETTLE_MS)
        while (true) {
            val t = LocalDateTime.now()
            var got = false
            quietly { pictures(fronts.warm(FrontMoment.at(t, sky))); got = true }
            quietly { quiz.dayStatus(t.toLocalDate()) }
            // no network at the start: it asks again in a minute, not at the next part of the day
            val turn = FrontMoment.lasts(t).toMillis() + 1_000L
            delay(if (got) turn else minOf(turn, RETRY_MS))
        }
    }

    private fun pictures(f: AssistantFront) {
        val loader = SingletonImageLoader.get(ctx)
        for (url in f.pictures(ctx.resources.displayMetrics.density)) loader.enqueue(ImageRequest.Builder(ctx).data(url).build())
    }

    private companion object { const val SETTLE_MS = 700L; const val RETRY_MS = 60_000L }
}

/** What the page shows before anything is touched: the first four requests and the cards, in the sizes they are drawn. */
internal fun AssistantFront.pictures(density: Float): List<String> = buildList {
    for (r in deals.firstOrNull().orEmpty()) for (i in r.images) {
        add(i.url(256))
        if (r.icon == FrontIcon.Covers) add(i.url((44 * density).roundToInt()))
    }
    for (c in cards) for (i in c.images) add(i.url(if (c.kind == "artist") 512 else ((if (c.kind == "sample") 88 else 76) * density).roundToInt()))
}.filterNotNull().distinct()
