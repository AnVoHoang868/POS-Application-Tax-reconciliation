package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.local.room.chat.AiChatDao
import com.pos.tax.reconciliation.data.local.room.chat.AiConversationEntity
import com.pos.tax.reconciliation.data.local.room.chat.AiMessageEntity
import com.pos.tax.reconciliation.domain.model.ai.AiAnswer
import com.pos.tax.reconciliation.domain.model.ai.AiCitation
import com.pos.tax.reconciliation.domain.model.ai.AiConversationLimits
import com.pos.tax.reconciliation.domain.model.ai.AiConversationSummary
import com.pos.tax.reconciliation.domain.model.ai.AiRole
import com.pos.tax.reconciliation.domain.model.ai.AiStoredMessage
import com.pos.tax.reconciliation.domain.repository.AiConversationRepository
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@JsonClass(generateAdapter = true)
data class StoredCitation(
    val n: Int,
    val docNumber: String,
    val docTitle: String,
    val article: String,
    val clause: String? = null,
    val amendedBy: String? = null
)

/** Citations are stored as JSON inside the message row; a damaged value reads back as "no citations". */
class AiCitationCodec(moshi: Moshi) {
    private val adapter = moshi.adapter<List<StoredCitation>>(
        Types.newParameterizedType(List::class.java, StoredCitation::class.java)
    )

    fun encode(citations: List<AiCitation>): String? =
        citations.takeIf { it.isNotEmpty() }
            ?.map { StoredCitation(it.n, it.docNumber, it.docTitle, it.article, it.clause, it.amendedBy) }
            ?.let(adapter::toJson)

    fun decode(json: String?): List<AiCitation> {
        if (json.isNullOrBlank()) return emptyList()
        val stored = runCatching { adapter.fromJson(json) }.getOrNull() ?: return emptyList()
        return stored.map { AiCitation(it.n, it.docNumber, it.docTitle, it.article, it.clause, it.amendedBy) }
    }
}

/** Title of a new chat: the first question on one line, cut to [AiConversationLimits.TITLE_MAX_CHARS]. */
fun titleFromQuestion(question: String): String {
    val oneLine = question.trim().replace(Regex("\\s+"), " ")
    return if (oneLine.length <= AiConversationLimits.TITLE_MAX_CHARS) oneLine
    else oneLine.take(AiConversationLimits.TITLE_MAX_CHARS - 1).trimEnd() + "…"
}

@Singleton
class AiConversationRepositoryImpl @Inject constructor(
    private val dao: AiChatDao,
    private val tokenManager: TokenManager,
    moshi: Moshi
) : AiConversationRepository {

    private val codec = AiCitationCodec(moshi)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(): Flow<List<AiConversationSummary>> =
        tokenManager.sessionFlow.flatMapLatest { (token, userId) ->
            if (token == null || userId == null) flowOf(emptyList())
            else dao.observeConversations(userId).map { rows -> rows.map { AiConversationSummary(it.id, it.title, it.updatedAt) } }
        }

    override suspend fun load(id: String): List<AiStoredMessage> {
        val owner = tokenManager.getUserId() ?: return emptyList()
        if (dao.owns(id, owner) == 0) return emptyList()
        return dao.messages(id).map { row ->
            AiStoredMessage(
                role = if (row.role == AiRole.USER.wire) AiRole.USER else AiRole.ASSISTANT,
                text = row.text,
                citations = codec.decode(row.citationsJson)
            )
        }
    }

    override suspend fun appendTurn(conversationId: String?, question: String, answer: AiAnswer): String? {
        val owner = tokenManager.getUserId() ?: return null
        val now = System.currentTimeMillis()
        // A chat that was deleted or belongs to someone else is not appended to: start a fresh one instead.
        val existing = conversationId?.takeIf { dao.owns(it, owner) > 0 }
        val id = existing ?: UUID.randomUUID().toString()
        val created = if (existing == null) {
            AiConversationEntity(id, owner, titleFromQuestion(question), createdAt = now, updatedAt = now)
        } else null
        dao.appendTurn(
            conversation = created,
            conversationId = id,
            pair = listOf(
                AiMessageEntity(conversationId = id, role = AiRole.USER.wire, text = question, citationsJson = null, createdAt = now),
                AiMessageEntity(
                    conversationId = id, role = AiRole.ASSISTANT.wire, text = answer.answer,
                    citationsJson = codec.encode(answer.citations), createdAt = now
                )
            ),
            now = now
        )
        return id
    }

    override suspend fun rename(id: String, title: String) {
        val owner = tokenManager.getUserId() ?: return
        val clean = title.trim().take(AiConversationLimits.TITLE_MAX_CHARS)
        if (clean.isNotEmpty()) dao.rename(id, owner, clean)
    }

    override suspend fun delete(id: String) {
        val owner = tokenManager.getUserId() ?: return
        dao.delete(id, owner)
    }
}
