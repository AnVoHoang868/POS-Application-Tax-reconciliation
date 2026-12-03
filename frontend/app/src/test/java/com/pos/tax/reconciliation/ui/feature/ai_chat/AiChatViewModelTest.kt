package com.pos.tax.reconciliation.ui.feature.ai_chat

import app.cash.turbine.test
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiCitation
import com.pos.tax.reconciliation.domain.model.ai.AiErrorCode
import com.pos.tax.reconciliation.domain.model.ai.AiRole
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.pos.tax.reconciliation.domain.model.ai.AiUsage
import com.pos.tax.reconciliation.domain.usecase.ai.AskAiUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.GetAiUsageUseCase
import com.pos.tax.reconciliation.ui.feature.cashbook.apiError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M13 chat: send, history, one question at a time, retry, quota, limits, offline. */
@OptIn(ExperimentalCoroutinesApi::class)
class AiChatViewModelTest {

    private val ask = mockk<AskAiUseCase>()
    private val usage = mockk<GetAiUsageUseCase>()

    /** Every (message, history) the ViewModel sent to the use case. */
    private val calls = mutableListOf<Pair<String, List<AiTurn>>>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { usage() } returns AppResult.Success(AiUsage("2026-10", 4, 100))
        coEvery { ask(any(), any()) } coAnswers {
            calls += firstArg<String>() to secondArg<List<AiTurn>>()
            AppResult.Success(answer("tra loi ${calls.size}"))
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun answer(text: String, used: Int = 5, citations: List<AiCitation> = emptyList()) =
        AiAnswer(text, emptyList(), citations, AiUsage("2026-10", used, 100))

    private fun checker(canUse: Boolean = true) = PermissionChecker().apply {
        update(if (canUse) listOf(Permissions.AI_USE) else emptyList())
    }

    private val store = FakeAiConversationRepository()

    private fun vm(canUse: Boolean = true) = AiChatViewModel(
        checker(canUse), ask, usage,
        store.observeUseCase(), store.loadUseCase(), store.saveUseCase(), store.renameUseCase(), store.deleteUseCase()
    )

    private fun AiChatViewModel.type(text: String) = onEvent(AiChatUiEvent.OnInputChanged(text))

    private fun AiChatViewModel.sendText(text: String) {
        type(text)
        onEvent(AiChatUiEvent.OnSend)
    }

    // ---- State of the screen ----

    @Test
    fun `permission flag gates the screen`() {
        assertTrue(vm(canUse = true).uiState.value.canUse)
        val noAccess = vm(canUse = false).uiState.value
        assertTrue(noAccess.noPermission)
        assertFalse(noAccess.canAsk)
    }

    @Test
    fun `usage loads on resume and fills the subtitle data`() {
        val v = vm()
        assertNull(v.uiState.value.usage)
        v.onEvent(AiChatUiEvent.OnScreenResumed)
        assertEquals(AiUsage("2026-10", 4, 100), v.uiState.value.usage)
        assertEquals(96, v.uiState.value.usage?.remaining)
    }

    @Test
    fun `usage load failure only hides the subtitle and chat still works`() {
        coEvery { usage() } returns AppResult.Failure(AppError.Network())
        val v = vm()
        v.onEvent(AiChatUiEvent.OnScreenResumed)
        assertNull(v.uiState.value.usage)
        v.sendText("hi")
        assertEquals(2, v.uiState.value.items.size)
    }

    @Test
    fun `suggestions show only while there is no message`() {
        val v = vm()
        assertTrue(v.uiState.value.showSuggestions)
        v.sendText("hi")
        assertFalse(v.uiState.value.showSuggestions)
    }

    // ---- Send ----

    @Test
    fun `successful send adds both bubbles, clears input and updates usage`() = runTest {
        val v = vm()
        val cite = AiCitation(1, "141/2026/NĐ-CP", "ND 141", "Điều 5", null, null)
        coEvery { ask(any(), any()) } returns AppResult.Success(answer("Nop 1% [1]", used = 9, citations = listOf(cite)))

        v.uiEffect.test {
            v.sendText("  Quy nay nop bao nhieu?  ")
            assertEquals(AiChatUiEffect.ScrollToBottom, awaitItem())
            assertEquals(AiChatUiEffect.ScrollToBottom, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        val s = v.uiState.value
        assertEquals("", s.input)
        assertFalse(s.isAnswering)
        assertEquals(9, s.usage?.used)
        val (user, bot) = s.items
        assertEquals("Quy nay nop bao nhieu?", (user as ChatItem.User).text)
        assertEquals(listOf(cite), (bot as ChatItem.Assistant).citations)
        coVerify(exactly = 1) { ask("Quy nay nop bao nhieu?", emptyList()) }
    }

    @Test
    fun `history holds only earlier finished turns`() {
        val v = vm()
        v.sendText("q1")
        v.sendText("q2")
        assertEquals(emptyList<AiTurn>(), calls[0].second)
        assertEquals(
            listOf(AiTurn(AiRole.USER, "q1"), AiTurn(AiRole.ASSISTANT, "tra loi 1")),
            calls[1].second
        )
        // The question being asked is never in its own history.
        assertTrue(calls[1].second.none { it.content == "q2" })
    }

    @Test
    fun `a suggestion sends at once and keeps the typed draft`() {
        val v = vm()
        v.type("draft")
        v.onEvent(AiChatUiEvent.OnSuggestion("Hang nao sap het?"))
        assertEquals("draft", v.uiState.value.input)
        assertEquals("Hang nao sap het?", calls.single().first)
    }

    @Test
    fun `second question while one is in flight is ignored`() {
        val gate = CompletableDeferred<AppResult<AiAnswer>>()
        coEvery { ask(any(), any()) } coAnswers { gate.await() }
        val v = vm()

        v.sendText("first")
        assertTrue(v.uiState.value.isAnswering)
        assertFalse(v.uiState.value.canSend)
        v.sendText("second")
        v.onEvent(AiChatUiEvent.OnSuggestion("third"))

        coVerify(exactly = 1) { ask(any(), any()) }
        gate.complete(AppResult.Success(answer("ok")))
        assertFalse(v.uiState.value.isAnswering)
        // Free again after the answer.
        v.sendText("fourth")
        coVerify(exactly = 2) { ask(any(), any()) }
    }

    @Test
    fun `message over 1000 characters is blocked before any API call`() {
        val v = vm()
        v.type("x".repeat(1001))
        assertTrue(v.uiState.value.isTooLong)
        assertFalse(v.uiState.value.canSend)
        v.onEvent(AiChatUiEvent.OnSend)
        coVerify(exactly = 0) { ask(any(), any()) }
        assertTrue(v.uiState.value.items.isEmpty())

        v.type("x".repeat(1000))
        assertTrue(v.uiState.value.canSend)
    }

    @Test
    fun `blank input cannot be sent`() {
        val v = vm()
        v.sendText("   ")
        coVerify(exactly = 0) { ask(any(), any()) }
    }

    @Test
    fun `counter shows only within 100 characters of the limit`() {
        val v = vm()
        v.type("x".repeat(900))
        assertFalse(v.uiState.value.showCounter)
        v.type("x".repeat(901))
        assertTrue(v.uiState.value.showCounter)
    }

    // ---- Offline ----

    @Test
    fun `offline blocks send but typing still works`() {
        val v = vm()
        v.onEvent(AiChatUiEvent.OnConnectivityChanged(false))
        v.type("hi")
        assertEquals("hi", v.uiState.value.input)
        assertTrue(v.uiState.value.inputEnabled)
        assertFalse(v.uiState.value.canSend)
        v.onEvent(AiChatUiEvent.OnSend)
        coVerify(exactly = 0) { ask(any(), any()) }

        v.onEvent(AiChatUiEvent.OnConnectivityChanged(true))
        assertTrue(v.uiState.value.canSend)
    }

    // ---- Errors ----

    @Test
    fun `503 shows a busy row and Retry sends the same question again`() {
        var fail = true
        coEvery { ask(any(), any()) } coAnswers {
            calls += firstArg<String>() to secondArg<List<AiTurn>>()
            if (fail) AppResult.Failure(apiError(AiErrorCode.UNAVAILABLE, status = 503)) else AppResult.Success(answer("ok"))
        }
        val v = vm()
        v.sendText("Doanh thu?")

        val error = v.uiState.value.items.last() as ChatItem.Error
        assertEquals(AiErrorKind.Busy, error.kind)
        assertEquals("Doanh thu?", error.question)
        assertEquals(2, v.uiState.value.items.size) // user bubble + error row
        assertFalse(v.uiState.value.isAnswering)

        fail = false
        v.onEvent(AiChatUiEvent.OnRetry(error.id))

        assertEquals(2, calls.size)
        assertEquals("Doanh thu?", calls[1].first)
        // The failed attempt never became history.
        assertEquals(emptyList<AiTurn>(), calls[1].second)
        val items = v.uiState.value.items
        assertEquals(2, items.size) // one user bubble (not duplicated) + the answer
        assertTrue(items[0] is ChatItem.User)
        assertTrue(items[1] is ChatItem.Assistant)
    }

    @Test
    fun `retry is ignored while another question is in flight`() {
        coEvery { ask(any(), any()) } returns AppResult.Failure(apiError(AiErrorCode.UNAVAILABLE, status = 503))
        val v = vm()
        v.sendText("q")
        val error = v.uiState.value.items.last() as ChatItem.Error

        val gate = CompletableDeferred<AppResult<AiAnswer>>()
        coEvery { ask(any(), any()) } coAnswers { gate.await() }
        v.onEvent(AiChatUiEvent.OnRetry(error.id))
        v.onEvent(AiChatUiEvent.OnRetry(error.id))

        coVerify(exactly = 2) { ask(any(), any()) } // the first send + exactly one retry
        gate.complete(AppResult.Success(answer("ok")))
    }

    @Test
    fun `timeout shows a timeout row that can be retried`() {
        coEvery { ask(any(), any()) } returns AppResult.Failure(AppError.Network("slow", isTimeout = true))
        val v = vm()
        v.sendText("q")
        assertEquals(AiErrorKind.Timeout, (v.uiState.value.items.last() as ChatItem.Error).kind)
    }

    @Test
    fun `connection loss and unknown errors get their own rows`() {
        coEvery { ask(any(), any()) } returns AppResult.Failure(AppError.Network())
        val v = vm()
        v.sendText("q")
        assertEquals(AiErrorKind.Network, (v.uiState.value.items.last() as ChatItem.Error).kind)

        coEvery { ask(any(), any()) } returns AppResult.Failure(apiError("SOMETHING_ELSE", status = 500))
        v.sendText("q2")
        assertEquals(AiErrorKind.Generic, (v.uiState.value.items.last() as ChatItem.Error).kind)
    }

    @Test
    fun `QUOTA_EXCEEDED locks the input, shows the card data and keeps the text`() {
        coEvery { ask(any(), any()) } returns AppResult.Failure(
            apiError(AiErrorCode.QUOTA_EXCEEDED, status = 403, details = mapOf("quota" to "ai", "limit" to 100.0, "usage" to 100.0))
        )
        val v = vm()
        v.onEvent(AiChatUiEvent.OnScreenResumed) // gives the period "2026-10"
        v.sendText("Doanh thu?")

        val s = v.uiState.value
        assertTrue(s.quotaExhausted)
        assertEquals(100, s.usage?.limit)
        assertEquals("2026-10", s.usage?.period)
        assertFalse(s.inputEnabled)
        assertFalse(s.canSend)
        assertEquals("Doanh thu?", s.input)
        assertTrue(s.items.isEmpty()) // the unanswered bubble was taken back
        assertEquals(10 to 2026, parseUsagePeriod("2026-10"))
    }

    @Test
    fun `quota used up by an answer also locks the input`() {
        coEvery { ask(any(), any()) } returns AppResult.Success(answer("last one", used = 100))
        val v = vm()
        v.sendText("q")
        assertTrue(v.uiState.value.quotaExhausted)
        assertFalse(v.uiState.value.inputEnabled)
    }

    @Test
    fun `server AI_MESSAGE_TOO_LONG shows the error under the input and restores the text`() {
        coEvery { ask(any(), any()) } returns AppResult.Failure(apiError(AiErrorCode.MESSAGE_TOO_LONG, status = 400))
        val v = vm()
        v.sendText("hello")
        val s = v.uiState.value
        assertTrue(s.serverTooLong)
        assertEquals("hello", s.input)
        assertTrue(s.items.isEmpty())
        v.type("hello!")
        assertFalse(v.uiState.value.serverTooLong)
    }

    // ---- History limits ----

    @Test
    fun `history never exceeds 50 turns and always starts with a user turn`() {
        val v = vm()
        repeat(30) { v.sendText("q$it") }

        assertEquals(30, calls.size)
        assertTrue(calls.all { it.second.size <= 50 })
        assertEquals(50, calls.last().second.size)
        assertEquals(AiRole.USER, calls.last().second.first().role)
        // Oldest pairs were dropped: 29 earlier pairs, the newest 25 kept, so the first kept question is q4.
        assertEquals("q4", calls.last().second.first().content)
    }

    @Test
    fun `each turn sent as history is cut to 4000 characters`() {
        coEvery { ask(any(), any()) } coAnswers {
            calls += firstArg<String>() to secondArg<List<AiTurn>>()
            AppResult.Success(answer("a".repeat(5000)))
        }
        val v = vm()
        v.sendText("q1")
        v.sendText("q2")
        val assistantTurn = calls[1].second.last()
        assertEquals(4000, assistantTurn.content.length)
        // The screen still shows the whole answer.
        assertEquals(5000, (v.uiState.value.items[1] as ChatItem.Assistant).text.length)
    }

    @Test
    fun `message ids are unique so list keys never clash`() {
        val v = vm()
        repeat(3) { v.sendText("q$it") }
        val ids = v.uiState.value.items.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertNotNull(ids.firstOrNull())
    }
}
