package io.github.valeriisynenko.claudestat.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelPricingTest {
    private val million = 1_000_000L

    @Test
    fun costUsesAllFiveRates() {
        // Opus 5.5: input 4, output 20, 5m write 4×1.25, 1h write 4×2, read 0.20.
        val u = TokenUsage(million, million, million, million, million)
        assertEquals(4.0 + 20.0 + 5.0 + 8.0 + 0.20, ModelPricing.cost("claude-opus-5-5", u)!!, 1e-9)
    }

    @Test
    fun datedIdMatches() =
        assertEquals(5.0, ModelPricing.cost("claude-haiku-4-5-20251001", TokenUsage(output = million))!!, 1e-9)

    @Test
    fun idWithoutMinorVersionMatches() =
        assertEquals(2.0, ModelPricing.cost("claude-sonnet-5", TokenUsage(input = million))!!, 1e-9)

    @Test
    fun unknownModelIsNull() {
        assertNull(ModelPricing.cost("claude-foo-9", TokenUsage(input = 1)))
        assertNull(ModelPricing.cost("<synthetic>", TokenUsage(input = 1)))
    }

    @Test
    fun mapWithUnknownIsNull() = assertNull(
        ModelPricing.cost(mapOf("claude-opus-5-5" to TokenUsage(input = 1), "claude-foo-9" to TokenUsage(input = 1))),
    )

    @Test
    fun emptyMapIsNull() = assertNull(ModelPricing.cost(emptyMap()))

    @Test
    fun mapSumsModels() = assertEquals(
        4.0 + 2.0,
        ModelPricing.cost(mapOf("claude-opus-5-5" to TokenUsage(input = million), "claude-sonnet-5-5" to TokenUsage(input = million)))!!,
        1e-9,
    )

    @Test
    fun displayNames() {
        assertEquals("Opus 5.5", ModelPricing.displayName("claude-opus-5-5"))
        assertEquals("Haiku 4.5", ModelPricing.displayName("claude-haiku-4-5-20251001"))
        assertEquals("Sonnet 5", ModelPricing.displayName("claude-sonnet-5"))
        assertEquals("<synthetic>", ModelPricing.displayName("<synthetic>"))
    }

    @Test
    fun plusAndTotal() {
        val s = TokenUsage(1, 2, 3, 4, 5) + TokenUsage(10, 20, 30, 40, 50)
        assertEquals(TokenUsage(11, 22, 33, 44, 55), s)
        assertEquals(165L, s.total)
    }

    @Test
    fun zeroUsageUnknownModelDoesNotBlankCost() = assertEquals(
        4.0,
        ModelPricing.cost(mapOf("claude-opus-5-5" to TokenUsage(input = million), "<synthetic>" to TokenUsage()))!!,
        1e-9,
    )
}
