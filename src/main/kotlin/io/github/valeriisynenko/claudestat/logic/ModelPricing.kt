package io.github.valeriisynenko.claudestat.logic

/** Token counts of one or more model replies, split the way they are billed. */
data class TokenUsage(
    val input: Long = 0,
    val output: Long = 0,
    val cacheWrite5m: Long = 0,
    val cacheWrite1h: Long = 0,
    val cacheRead: Long = 0,
) {
    val total: Long get() = input + output + cacheWrite5m + cacheWrite1h + cacheRead

    operator fun plus(o: TokenUsage) = TokenUsage(
        input + o.input,
        output + o.output,
        cacheWrite5m + o.cacheWrite5m,
        cacheWrite1h + o.cacheWrite1h,
        cacheRead + o.cacheRead,
    )
}

/** Anthropic API list prices, to estimate what a subagent cost. Unknown models have no price (never $0). */
object ModelPricing {
    /** $ per million tokens. Cache writes are 1.25× (5 min) and 2× (1 h) of input. */
    private class Rates(val input: Double, val output: Double, val cacheRead: Double)

    // First-party API prices as of 2026-10-06. Keyed by "<family>-<major>[-<minor>]" without "claude-" and date suffix.
    // Haiku 5.5 uses its ≤100K-prompt rate.
    private val RATES = mapOf(
        "fable-5-1" to Rates(10.0, 50.0, 0.25),
        "mythos-5-1" to Rates(10.0, 50.0, 0.25),
        "fable-5" to Rates(10.0, 50.0, 1.0),
        "mythos-5" to Rates(10.0, 50.0, 1.0),
        "opus-5-5" to Rates(4.0, 20.0, 0.20),
        "opus-5" to Rates(5.0, 25.0, 0.50),
        "opus-4-8" to Rates(5.0, 25.0, 0.50),
        "opus-4-7" to Rates(5.0, 25.0, 0.50),
        "opus-4-6" to Rates(5.0, 25.0, 0.50),
        "sonnet-5-5" to Rates(2.0, 10.0, 0.20),
        "sonnet-5" to Rates(2.0, 10.0, 0.20),
        "sonnet-4-6" to Rates(3.0, 15.0, 0.30),
        "haiku-5-5" to Rates(0.10, 0.50, 0.01),
        "haiku-4-5" to Rates(1.0, 5.0, 0.10),
    )

    private val ID = Regex("""^claude-([a-z]+)-(\d+)(?:-(\d{1,2}))?(?:-\d{8})?$""")

    fun cost(modelId: String, u: TokenUsage): Double? {
        val r = RATES[key(modelId) ?: return null] ?: return null
        return (u.input * r.input + u.output * r.output + u.cacheWrite5m * r.input * 1.25 +
            u.cacheWrite1h * r.input * 2.0 + u.cacheRead * r.cacheRead) / 1_000_000.0
    }

    /** Sum over models; null when nothing was used or a model that used tokens has no price. */
    fun cost(byModel: Map<String, TokenUsage>): Double? {
        val used = byModel.filterValues { it.total > 0 }
        if (used.isEmpty()) return null
        var sum = 0.0
        for ((model, u) in used) sum += cost(model, u) ?: return null
        return sum
    }

    /** "claude-opus-5-5" → "Opus 5.5"; anything unrecognised is returned as is. */
    fun displayName(modelId: String): String {
        val m = ID.matchEntire(modelId) ?: return modelId
        val (family, major, minor) = m.destructured
        return family.replaceFirstChar { it.uppercase() } + " " + major + (if (minor.isNotEmpty()) ".$minor" else "")
    }

    private fun key(modelId: String): String? {
        val m = ID.matchEntire(modelId) ?: return null
        val (family, major, minor) = m.destructured
        return "$family-$major" + (if (minor.isNotEmpty()) "-$minor" else "")
    }
}
