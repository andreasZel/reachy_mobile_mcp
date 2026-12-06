package io.github.andreaszel.reachymobile.router

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

// Laya when its top option reaches the threshold, else the fallback router
class LayaRouter(private val model: () -> LayaModel?, private val fallback: Router = KeywordRouter(), private val threshold: Float = DEFAULT_THRESHOLD, private val onDecision: (LayaDecision) -> Unit = {}, private val log: (String) -> Unit = {}) : Router {
    @Volatile
    private var last: LayaDecision? = null

    override suspend fun route(text: String): Route = decide(text).route

    // CommandTranscriber and CommandExecutor route the same transcript, so keep the last one
    suspend fun decide(text: String): LayaDecision {
        last?.takeIf { it.text == text }?.let { return it }
        val started = System.nanoTime()
        var reason: String? = null
        val probabilities = try {
            withContext(Dispatchers.Default) { model()?.probabilities(text) }.also { if (it == null) reason = "No Laya model" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reason = "Laya failed: ${e.message ?: e::class.simpleName}"
            null
        }
        val best = probabilities?.indices?.maxByOrNull { probabilities[it] }
        if (probabilities != null && best != null && probabilities[best] < threshold) reason = String.format(Locale.ROOT, "Low confidence: %s %.2f", LayaSequence.OPTIONS[best].name, probabilities[best])
        val route = if (reason == null && best != null) LayaSequence.OPTIONS[best].route else fallback.route(text)
        val decision = LayaDecision(text, probabilities?.toList(), route, reason == null, reason, (System.nanoTime() - started) / 1_000_000)
        last = decision
        log("Route \"$text\" -> $route by ${if (decision.byLaya) "Laya" else "keyword ($reason)"} in ${decision.tookMs} ms")
        onDecision(decision)
        return decision
    }

    companion object {
        const val DEFAULT_THRESHOLD = 0.8f
    }
}

data class LayaDecision(val text: String, val probabilities: List<Float>?, val route: Route, val byLaya: Boolean, val fallbackReason: String?, val tookMs: Long)
