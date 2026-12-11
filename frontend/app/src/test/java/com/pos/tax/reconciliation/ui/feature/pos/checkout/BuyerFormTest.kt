package com.pos.tax.reconciliation.ui.feature.pos.checkout

import com.pos.tax.reconciliation.domain.model.pos.BuyerRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuyerFormTest {

    @Test
    fun taxCodeAcceptsTenOrThirteenDigitsAndDropsTheBranchHyphen() {
        assertEquals("0102030405", BuyerRules.normalizeTaxCode("0102030405"))
        assertEquals("0102030405001", BuyerRules.normalizeTaxCode("0102030405-001"))
        assertNull(BuyerRules.normalizeTaxCode("12345"))
        assertNull(BuyerRules.normalizeTaxCode("01020304AB"))
        assertNull(BuyerRules.normalizeTaxCode(""))
    }

    @Test
    fun emailIsOptionalButMustLookLikeAnEmail() {
        assertTrue(BuyerRules.isValidEmail(""))
        assertTrue(BuyerRules.isValidEmail("ketoan@example.com"))
        assertFalse(BuyerRules.isValidEmail("khong-co-a-cong"))
    }

    @Test
    fun switchOffSendsNoBuyerAndNeverBlocksCheckout() {
        val state = CheckoutUiState(buyerEnabled = false, buyerTaxCode = "abc")

        assertNull(state.buyerParams())
        assertTrue(state.buyerValid)
    }

    @Test
    fun companyNeedsTaxCodeAndName() {
        val empty = CheckoutUiState(buyerEnabled = true)
        assertFalse(empty.buyerValid)

        val noName = empty.copy(buyerTaxCode = "0102030405")
        assertFalse(noName.buyerValid)

        val ok = noName.copy(buyerName = " Công ty A ")
        assertTrue(ok.buyerValid)
        assertEquals("Công ty A", ok.buyerParams()?.name)
        assertEquals("company", ok.buyerParams()?.type)
    }

    @Test
    fun badTaxCodeOrEmailIsFlaggedAndBlocksSubmit() {
        val state = CheckoutUiState(
            buyerEnabled = true, buyerTaxCode = "123", buyerName = "A", buyerEmail = "sai"
        )

        assertTrue(state.buyerTaxCodeInvalid)
        assertTrue(state.buyerEmailInvalid)
        assertFalse(state.buyerValid)
    }
}
