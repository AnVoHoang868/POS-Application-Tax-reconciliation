package com.pos.tax.reconciliation.ui.feature.ai_chat

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiCitation
import com.pos.tax.reconciliation.domain.model.ai.AiConversationLimits
import com.pos.tax.reconciliation.domain.model.ai.AiTurn
import com.pos.tax.reconciliation.domain.model.ai.AiUsage
import com.pos.tax.reconciliation.domain.usecase.ai.AskAiUseCase
import com.pos.tax.reconciliation.domain.usecase.ai.GetAiUsageUseCase
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M13 chat history kept on the phone: new chat, reopen and continue, rename, delete. */
@OptIn(ExperimentalCoroutinesApi::class)
class AiChatHistoryViewModelTest {

    private val ask = mockk<AskAiUseCase>()
    private val usage = mockk<GetAiUsageUseCase>()
    private val store = FakeAiConversationRepository()
    private val sentHistories = mutableListOf<List<AiTurn>>()
    private var answerCount = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { usage() } returns AppResult.Success(AiUsage("2026-10", 4, 100))
        coEvery { ask(any(), any()) } coAnswers {
            sentHistories += secondArg<List<AiTurn>>()
            AppResult.Success(answer("tra loi ${++answerCount}"))
        }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun answer(text: String, citations: List<AiCitation> = emptyList()) =
        AiAnswer(text, emptyList(), citations, AiUsage("2026-10", 5, 100))

    private fun vm() = AiChatViewModel(
        PermissionChecker().apply { update(listOf(Permissions.AI_USE)) }, ask, usage,
        store.observeUseCase(), store.loadUseCase(), store.saveUseCase(), store.renameUseCase(), store.deleteUseCase()
    )

    private fun AiChatViewModel.say(text: String) {
        onEvent(AiChatUiEvent.OnInputChanged(text))
        onEvent(AiChatUiEvent.OnSend)
    }

    private val AiChatViewModel.state get() = uiState.value

    @Test
    fun `nothing is saved before the first answer`() {
        val v = vm()
        assertNull(v.state.conversationId)
        assertTrue(v.state.conversations.isEmpty())
    }

    @Test
    fun `the first answer creates a saved chat titled after the question`() {
        val v = vm()
        v.say("Doanh thu hom nay?")

        assertNotNull(v.state.conversationId)
        assertEquals(1, v.state.conversations.size)
        assertEquals("Doanh thu hom nay?", v.state.conversations.single().title)
    }

    @Test
    fun `later questions go into the same chat`() {
        val v = vm()
        v.say("cau 1")
        val id = v.state.conversationId
        v.say("cau 2")

        assertEquals(id, v.state.conversationId)
        assertEquals(1, v.state.conversations.size)
        assertEquals(4, store.messages.getValue(id!!).size)
    }

    @Test
    fun `a new chat clears the screen and the history sent to the server`() {
        val v = vm()
        v.say("cau 1")
        v.onEvent(AiChatUiEvent.OnNewChat)
        v.say("cau 2")

        assertTrue(sentHistories.last().isEmpty())
        assertEquals(2, v.state.conversations.size)
        assertEquals(2, v.state.items.size)
    }

    @Test
    fun `reopening a chat shows it and continues with its history`() {
        val v = vm()
        v.say("cau 1")
        val first = v.state.conversationId!!
        v.onEvent(AiChatUiEvent.OnNewChat)
        v.say("cau khac")
        v.onEvent(AiChatUiEvent.OnOpenConversation(first))

        assertEquals(first, v.state.conversationId)
        assertEquals(2, v.state.items.size)
        assertFalse(v.state.showHistory)

        v.say("cau 2 trong chat cu")

        assertEquals(listOf("cau 1", "tra loi 1"), sentHistories.last().map { it.content })
        assertEquals(4, store.messages.getValue(first).size)
        assertEquals(first, v.state.conversationId)
    }

    @Test
    fun `citations survive reopening`() {
        val citation = AiCitation(1, "141/2026/NĐ-CP", "Nghị định", "Điều 5", null, null)
        coEvery { ask(any(), any()) } returns AppResult.Success(answer("co nguon", listOf(citation)))
        val v = vm()
        v.say("thue?")
        val id = v.state.conversationId!!
        v.onEvent(AiChatUiEvent.OnNewChat)
        v.onEvent(AiChatUiEvent.OnOpenConversation(id))

        val reopened = v.state.items.last() as ChatItem.Assistant
        assertEquals(listOf(citation), reopened.citations)
    }

    @Test
    fun `history sent back is capped at the server limit`() {
        val v = vm()
        v.say("bat dau")
        val id = v.state.conversationId!!
        repeat(30) { v.say("cau $it") }
        v.onEvent(AiChatUiEvent.OnNewChat)
        v.onEvent(AiChatUiEvent.OnOpenConversation(id))
        v.say("cau cuoi")

        assertEquals(50, sentHistories.last().size)
        assertEquals("user", sentHistories.last().first().role.wire)
    }

    @Test
    fun `switching chat is ignored while a question is in flight`() {
        val gate = CompletableDeferred<Unit>()
        coEvery { ask(any(), any()) } coAnswers { gate.await(); AppResult.Success(answer("xong")) }
        val v = vm()
        v.say("dang hoi")

        assertTrue(v.state.isAnswering)
        assertFalse(v.state.canSwitchChat)
        v.onEvent(AiChatUiEvent.OnNewChat)
        assertEquals(1, v.state.items.size) // the pending question is still on screen
        gate.complete(Unit)
        assertEquals(2, v.state.items.size)
        assertNotNull(v.state.conversationId)
    }

    @Test
    fun `a storage failure does not break the chat`() {
        store.failSaving = true
        val v = vm()
        v.say("van hoi duoc")

        assertEquals(2, v.state.items.size)
        assertNull(v.state.conversationId)
        assertFalse(v.state.isAnswering)
    }

    @Test
    fun `rename needs confirmation and a non blank title`() {
        val v = vm()
        v.say("cau 1")
        val summary = v.state.conversations.single()

        v.onEvent(AiChatUiEvent.OnRenameClick(summary))
        assertEquals("cau 1", v.state.renameText)
        v.onEvent(AiChatUiEvent.OnRenameTextChanged("   "))
        assertFalse(v.state.canConfirmRename)
        v.onEvent(AiChatUiEvent.OnRenameConfirm)
        assertNotNull(v.state.renameTarget) // blank title: dialog stays open

        v.onEvent(AiChatUiEvent.OnRenameTextChanged("Thue quy 3"))
        v.onEvent(AiChatUiEvent.OnRenameConfirm)
        assertNull(v.state.renameTarget)
        assertEquals("Thue quy 3", v.state.conversations.single().title)
    }

    @Test
    fun `rename title is cut to the limit`() {
        val v = vm()
        v.say("cau 1")
        v.onEvent(AiChatUiEvent.OnRenameClick(v.state.conversations.single()))
        v.onEvent(AiChatUiEvent.OnRenameTextChanged("x".repeat(200)))

        assertEquals(AiConversationLimits.TITLE_MAX_CHARS, v.state.renameText.length)
    }

    @Test
    fun `deleting asks first and deleting the open chat starts a new one`() {
        val v = vm()
        v.say("cau 1")
        val summary = v.state.conversations.single()

        v.onEvent(AiChatUiEvent.OnDeleteClick(summary))
        assertNotNull(v.state.deleteTarget)
        v.onEvent(AiChatUiEvent.OnDeleteDismiss)
        assertEquals(1, v.state.conversations.size)

        v.onEvent(AiChatUiEvent.OnDeleteClick(summary))
        v.onEvent(AiChatUiEvent.OnDeleteConfirm)

        assertTrue(v.state.conversations.isEmpty())
        assertNull(v.state.conversationId)
        assertTrue(v.state.items.isEmpty())
    }

    @Test
    fun `deleting another chat keeps the open one`() {
        val v = vm()
        v.say("cau 1")
        val first = v.state.conversations.single()
        v.onEvent(AiChatUiEvent.OnNewChat)
        v.say("cau 2")
        val open = v.state.conversationId

        v.onEvent(AiChatUiEvent.OnDeleteClick(first))
        v.onEvent(AiChatUiEvent.OnDeleteConfirm)

        assertEquals(open, v.state.conversationId)
        assertEquals(2, v.state.items.size)
        assertEquals(1, v.state.conversations.size)
    }

    @Test
    fun `opening a chat that no longer exists changes nothing`() {
        val v = vm()
        v.say("cau 1")
        v.onEvent(AiChatUiEvent.OnHistoryClick)
        v.onEvent(AiChatUiEvent.OnOpenConversation("khong-co"))

        assertEquals(2, v.state.items.size)
        assertFalse(v.state.showHistory)
        assertFalse(v.state.isOpeningConversation)
    }
}
