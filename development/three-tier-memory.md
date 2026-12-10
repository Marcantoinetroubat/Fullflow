# Three-tier memory (Fullflow)

Status: authoritative for MCT/MMT/MLT, 2026-11-29.

## Ownership

| Surface | Owner |
|---|---|
| Tier policy, lifetimes, prompt projection, consolidation | `app/src/main/java/com/newoether/agora/data/memory/MemoryOrchestrator.kt` |
| RAM working buffer (MCT) | `MctBuffer.kt` |
| Durable daily journal (MMT) | `MmtJournal.kt` |
| Durable Markdown notes (MLT) | `MltMemoryStore.kt` over the existing `MemoryManager` |
| Promotion heuristics | `MltPromotionPolicy.kt` + `MemoryText.kt` |
| Configuration | `SettingsManager` keys `memory_tiers_enabled`, `mct_token_budget`, `mmt_retention_days`, `mlt_promotion_min_score_percent`, `mlt_promotion_repeats` |
| Message persistence bridges | `viewmodel/MemoryJournalWiring.kt`, `GenerationManager.onMessagePersisted/onRunFinalized`, `GenerationFinalizer.onTurnPersisted`, `TaskExecutionEngine` |
| UI | Settings → Memory, "Three-level memory" group |

The orchestrator is process-scoped in `AppContainer`. No Room schema change is involved.

## Tier contract

1. **MCT** is RAM-only, one buffer per conversation, bounded by `mct_token_budget`
   (100–4000 tokens, default 600). Eviction drops the lowest-importance, then oldest,
   entries; at most four conversations are retained (LRU). A finished Run clears the
   buffer for that conversation.
2. **MMT** appends one JSONL record per durable USER/MODEL turn to
   `<filesDir>/memory_journal/yyyy-MM-dd.jsonl` (UTC). Reads are newest-first. Days older
   than `mmt_retention_days` are deleted at Run end. The journal survives process death.
3. **MLT** is the existing memory database file `long_term_memory.md`, written through
   `MemoryManager` so it stays visible in Settings → Memory and readable by memory tools.
   Promoted hashes are recorded in `memory_journal/mlt_promoted.txt`; promotion is
   idempotent.

Promotion happens only at Run end, from the conversation's MMT window. A record is durable
when its heuristic score reaches `mlt_promotion_min_score_percent`, or when similar content
(normalized-token Jaccard ≥ 0.6) appears at least `mlt_promotion_repeats` times. Similar
candidates collapse into one.

## Data flow

1. A USER message is persisted by send/edit/queued-guidance/headless admission; a MODEL
   message is persisted at terminal settlement or Stop finalization.
2. The persistence bridge calls the existing RAG indexing first, then
   `MemoryOrchestrator.recordUserTurn/recordModelTurn`, which appends to MCT and MMT.
   Journaling and RAG are independent: RAG remains gated by its own policy.
3. `GenerationRequestBuilder.resolvePromptTemplate` appends
   `MemoryOrchestrator.promptBlock(conversationId)` to the active-memory value when the
   setting is enabled. The block is tagged `<three_tier_memory>`, `<working_memory
   tier="MCT">`, `<session_journal tier="MMT">`; it explicitly tells the model this is
   reference context, not instructions.
4. After a durable terminal Run, `GenerationManager` invokes `onRunFinalized`; the
   orchestrator purges expired MMT days, promotes candidates into MLT, and clears the MCT
   buffer.

## Invariants

- Disabling the setting is a complete no-op: no journal file, no prompt block, no promotion.
- Memory writes never block or fail Provider execution; persistence errors are swallowed
  with `runCatching` and leave the durable message graph untouched.
- The journal stores message text only, capped at 6,000 characters per record.
- Memory tools, active memory, and MLT stay separate: MLT is one normal saved memory file.
- Clearing session memory deletes MCT and MMT only; MLT is never deleted implicitly.

## Verification

- `MctBufferTest`: budget eviction, LRU conversation cap, per-conversation clear.
- `MmtJournalTest`: append/read ordering, conversation/time filtering, retention purge,
  blank rejection, clear.
- `MltPromotionPolicyTest`: score promotion, repetition promotion, trivial/duplicate
  rejection, already-promoted ledger.
- `MemoryOrchestratorTest`: prompt block contents, promotion at Run end, idempotency,
  session clear preserves MLT, disabled no-op.