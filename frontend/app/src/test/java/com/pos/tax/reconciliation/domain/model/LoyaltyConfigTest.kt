package com.pos.tax.reconciliation.domain.model

import com.pos.tax.reconciliation.domain.model.store.LoyaltyConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoyaltyConfigTest {
    @Test
    fun `chi bat khi dat du ca hai gia tri`() {
        assertTrue(LoyaltyConfig(earnPerAmount = 10_000, redeemValue = 1_000).isEnabled)
        assertFalse(LoyaltyConfig(earnPerAmount = 10_000, redeemValue = null).isEnabled)
        assertFalse(LoyaltyConfig(earnPerAmount = null, redeemValue = 1_000).isEnabled)
        assertFalse(LoyaltyConfig.Disabled.isEnabled)
    }

    @Test
    fun `gia tri bang 0 coi la tat`() {
        assertFalse(LoyaltyConfig(earnPerAmount = 0, redeemValue = 1_000).isEnabled)
        assertFalse(LoyaltyConfig(earnPerAmount = 10_000, redeemValue = 0).isEnabled)
    }
}
