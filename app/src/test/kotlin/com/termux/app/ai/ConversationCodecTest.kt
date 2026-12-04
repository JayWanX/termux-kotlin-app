package com.termux.app.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the conversation format.
 *
 * The format is a contract that outlives the app version: a conversation written today has to open after an
 * upgrade. These cases pin the parts that would silently corrupt it — block ordering, the fields a step
 * needs to be redrawn, and the size cap that keeps the database from growing without bound.
 */
class ConversationCodecTest {

    private fun roundTrip(blocks: List<TurnBlock>): List<TurnBlock> =
        ConversationCodec.decode(ConversationCodec.encode(blocks))

    @Test
    fun `block order survives the round trip`() {
        // Order is the whole point of the block model: reasoning, then a call, then the answer.
        val original = listOf(
            TurnBlock.Reasoning(text = "先想想", elapsedMs = 1200L, finished = true),
            TurnBlock.Step(
                TurnStep(
                    tool = "read_file",
                    subject = "~/a.txt",
                    detail = "12 lines",
                    finished = true,
                ),
            ),
            TurnBlock.Text("答案。"),
        )
        val restored = roundTrip(original)
        assertEquals(
            listOf("Reasoning", "Step", "Text"),
            restored.map { it::class.simpleName },
        )
    }

    @Test
    fun `a step keeps every field the row needs`() {
        val step = TurnStep(
            tool = "send_command",
            subject = "nohup ./ofm.sh &",
            purpose = "启动 ofm 服务",
            detail = "exit 0",
            finished = true,
            isError = false,
            fullArguments = "{\"command\":\"nohup ./ofm.sh &\"}",
            fullResult = "started",
        )
        val restored = (roundTrip(listOf(TurnBlock.Step(step))).single() as TurnBlock.Step).step
        assertEquals(step, restored)
    }

    @Test
    fun `a failed step stays failed`() {
        val step = TurnStep(tool = "send_command", detail = "Error: nope", finished = true, isError = true)
        val restored = (roundTrip(listOf(TurnBlock.Step(step))).single() as TurnBlock.Step).step
        assertTrue(restored.isError)
    }

    @Test
    fun `reasoning keeps its text, duration and finished flag`() {
        val block = TurnBlock.Reasoning(text = "推理过程", elapsedMs = 3200L, finished = true)
        val restored = roundTrip(listOf(block)).single() as TurnBlock.Reasoning
        assertEquals("推理过程", restored.text)
        assertEquals(3200L, restored.elapsedMs)
        assertTrue(restored.finished)
    }

    @Test
    fun `an unfinished reasoning block stays unfinished`() {
        // Otherwise a conversation opened mid-thought would read "思考了 0 毫秒" instead of "思考中".
        val block = TurnBlock.Reasoning(text = "…", elapsedMs = 0L, finished = false)
        assertFalse((roundTrip(listOf(block)).single() as TurnBlock.Reasoning).finished)
    }

    @Test
    fun `a huge tool result is capped`() {
        // A read_file can be 256KB; an unbounded column would take a few hundred turns to reach hundreds of
        // megabytes.
        val huge = "x".repeat(ConversationCodec.MAX_STORED_RESULT_CHARS * 2)
        val step = TurnStep(tool = "read_file", subject = "~/big.log", fullResult = huge)
        val restored = (roundTrip(listOf(TurnBlock.Step(step))).single() as TurnBlock.Step).step

        assertTrue(
            "a stored result must be capped, got ${restored.fullResult.length} chars",
            restored.fullResult.length <=
                ConversationCodec.MAX_STORED_RESULT_CHARS + ConversationCodec.TRUNCATION_MARKER.length,
        )
        assertTrue(
            "a truncated result must say so, or it is indistinguishable from a short one",
            restored.fullResult.endsWith(ConversationCodec.TRUNCATION_MARKER),
        )
    }

    @Test
    fun `a result under the cap is stored verbatim`() {
        val text = "short output"
        val step = TurnStep(tool = "send_command", fullResult = text)
        val restored = (roundTrip(listOf(TurnBlock.Step(step))).single() as TurnBlock.Step).step
        assertEquals(text, restored.fullResult)
        assertFalse(restored.fullResult.contains(ConversationCodec.TRUNCATION_MARKER))
    }

    @Test
    fun `an empty block list round trips`() {
        assertTrue(roundTrip(emptyList()).isEmpty())
    }

    @Test
    fun `a corrupt string decodes to nothing rather than throwing`() {
        // A conversation written by a newer version, or a partially written row, must not crash the panel.
        assertTrue(ConversationCodec.decode("not json").isEmpty())
        assertTrue(ConversationCodec.decode("").isEmpty())
    }

    @Test
    fun `an unknown block type is skipped and the rest survives`() {
        // Forward compatibility: a new block kind from a later build should not make the whole message
        // unreadable, only draw without that one block.
        val raw = """[{"type":"text","text":"kept"},{"type":"future","text":"dropped"}]"""
        val restored = ConversationCodec.decode(raw)
        assertEquals(1, restored.size)
        assertEquals("kept", (restored.single() as TurnBlock.Text).text)
    }

    @Test
    fun `chinese and emoji survive`() {
        val text = "目录里有 12 个条目 🎉\n第二行"
        val restored = roundTrip(listOf(TurnBlock.Text(text))).single() as TurnBlock.Text
        assertEquals(text, restored.text)
    }
}

/**
 * An in-memory [AssistantStore] for tests.
 *
 * Exists because [AgentSession] now writes on every turn, and asserting on turn bookkeeping should not
 * require a database. Ordering, pinning and trimming are modelled here too, so the session's behaviour and
 * the store's contract can be tested against the same rules.
 *
 * The clock is **monotonic by default**, not `System.currentTimeMillis`. Two conversations created in the
 * same millisecond then share an `updatedAt`, and "most recent" becomes whichever the sort happened to put
 * first — a test that passes or fails depending on machine speed. A counter costs nothing and makes the
 * ordering deterministic.
 */
internal class FakeAssistantStore(
    private val clock: () -> Long = monotonicClock(),
) : AssistantStore {

    private data class Row(
        val id: String,
        val title: String,
        val createdAt: Long,
        var updatedAt: Long,
        var pinned: Boolean,
        val model: String,
        val endpoint: String,
    )

    private val rows = mutableListOf<Row>()
    private val messages = mutableMapOf<String, MutableList<Pair<Int, TurnMessage>>>()
    private val revision = MutableStateFlow(0)

    /** Every message written, in the order the store received it. For assertions about flushes. */
    val writeLog = mutableListOf<Pair<String, TurnMessage>>()

    override suspend fun create(title: String, model: String, endpoint: String): String {
        val id = "c${rows.size + 1}"
        rows += Row(id, title.take(40), clock(), clock(), false, model, endpoint)
        bump()
        return id
    }

    override suspend fun latestId(): String? =
        rows.maxByOrNull { it.updatedAt }?.id

    override suspend fun save(conversationId: String, message: TurnMessage, seq: Int) {
        writeLog += conversationId to message
        val list = messages.getOrPut(conversationId) { mutableListOf() }
        list.removeAll { it.second.id == message.id }
        list += seq to message
        list.sortBy { it.first }
        rows.firstOrNull { it.id == conversationId }?.updatedAt = clock()
        bump()
    }

    override fun conversations(): Flow<List<ConversationSummary>> = revision.map {
        rows.sortedWith(compareByDescending<Row> { it.pinned }.thenByDescending { it.updatedAt })
            .map { row ->
                val list = messages[row.id].orEmpty()
                ConversationSummary(
                    id = row.id,
                    title = row.title,
                    updatedAt = row.updatedAt,
                    pinned = row.pinned,
                    preview = list.lastOrNull()?.second?.text.orEmpty(),
                    messageCount = list.size,
                )
            }
    }

    override suspend fun load(conversationId: String): List<TurnMessage> =
        messages[conversationId].orEmpty().map { it.second }

    override suspend fun rename(conversationId: String, title: String) {
        rows.firstOrNull { it.id == conversationId }?.let {
            val index = rows.indexOf(it)
            rows[index] = it.copy(title = title.take(40))
            bump()
        }
    }

    override suspend fun setPinned(conversationId: String, pinned: Boolean) {
        rows.firstOrNull { it.id == conversationId }?.let {
            val index = rows.indexOf(it)
            rows[index] = it.copy(pinned = pinned)
            bump()
        }
    }

    override suspend fun delete(conversationId: String) {
        rows.removeAll { it.id == conversationId }
        messages.remove(conversationId)
        bump()
    }

    override suspend fun trim(keep: Int) {
        // Pinned rows are exempt, mirroring the DAO's query rather than filtering at the call site.
        val victims = rows.filter { !it.pinned }
            .sortedByDescending { it.updatedAt }
            .drop(keep)
        victims.forEach { row ->
            rows.removeAll { it.id == row.id }
            messages.remove(row.id)
        }
        if (victims.isNotEmpty()) bump()
    }

    private fun bump() {
        revision.value = revision.value + 1
    }

    /** Titles in list order, for ordering assertions. */
    suspend fun titles(): List<String> = rows.sortedWith(
        compareByDescending<Row> { it.pinned }.thenByDescending { it.updatedAt },
    ).map { it.title }

    private companion object {
        /** A clock that advances on every read, so no two writes can share an instant. */
        fun monotonicClock(): () -> Long {
            var tick = 1_700_000_000_000L
            return { tick++ }
        }
    }
}
