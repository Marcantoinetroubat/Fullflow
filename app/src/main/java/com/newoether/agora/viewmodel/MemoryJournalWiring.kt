package com.newoether.agora.viewmodel

import com.newoether.agora.data.memory.MemoryOrchestrator
import com.newoether.agora.data.repository.ConversationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Bridges durable message persistence into the three memory tiers while preserving the
 * existing RAG indexing contract (both happen, in that order).
 */
internal fun userTurnJournal(
    onRagIndex: (messageId: String, text: String) -> Unit,
    orchestrator: MemoryOrchestrator,
): (conversationId: String, messageId: String, text: String) -> Unit =
    { conversationId, messageId, text ->
        onRagIndex(messageId, text)
        orchestrator.recordUserTurn(conversationId, messageId, text)
    }

internal fun GenerationManager.installMemoryJournaling(
    orchestrator: MemoryOrchestrator,
    onRagIndex: (messageId: String, text: String) -> Unit,
    scope: CoroutineScope,
) {
    onMessagePersisted = { conversationId, messageId, text ->
        onRagIndex(messageId, text)
        orchestrator.recordModelTurn(conversationId, messageId, text)
    }
    onRunFinalized = { conversationId ->
        scope.launch(Dispatchers.IO) {
            runCatching { orchestrator.onRunFinished(conversationId) }
        }
    }
}

internal fun memoryAwareFinalizer(
    conversations: ConversationRepository,
    onRagIndex: (messageId: String, text: String) -> Unit,
    orchestrator: MemoryOrchestrator,
): GenerationFinalizer = GenerationFinalizer(
    conversations,
    onRagIndex,
    onTurnPersisted = { conversationId, messageId, role, text ->
        if (role == "user") {
            orchestrator.recordUserTurn(conversationId, messageId, text)
        } else {
            orchestrator.recordModelTurn(conversationId, messageId, text)
        }
    },
)