package com.termux.app.ai

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * One stored conversation.
 *
 * [updatedAt] is the sort key rather than [createdAt], because the list is a "what was I doing" list: a
 * conversation picked up again yesterday should float above one started later and abandoned.
 */
@Entity(tableName = "assistant_conversation")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Pinned conversations sort above everything else and are never trimmed. */
    val pinned: Boolean = false,
    val model: String,
    val endpoint: String,
)

/**
 * One stored message.
 *
 * [seq] is stored rather than relying on insertion order: an assistant message is written once when it
 * starts and rewritten on every flush, so its row id does not reflect the order it was spoken in.
 *
 * [blocksJson] holds the ordered block list. A separate table per block type would be three joins for
 * something that is only ever read whole.
 */
@Entity(
    tableName = "assistant_message",
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val seq: Int,
    val role: String,
    val text: String,
    val blocksJson: String,
    val reasoningChars: Int,
    val reasoningMs: Long,
    val createdAt: Long,
)

@Dao
interface AssistantDao {

    /**
     * The history list, most recently touched first, with pinned rows on top.
     *
     * Both list ordering and trimming read this, so a conversation never appears in one place and not the
     * other.
     */
    @Query("SELECT * FROM assistant_conversation ORDER BY pinned DESC, updatedAt DESC")
    fun conversations(): Flow<List<ConversationEntity>>

    /**
     * The history list with each row's preview and message count.
     *
     * A plain GROUP BY rather than window functions: `ROW_NUMBER() OVER` needs SQLite 3.25+, which the
     * bundled build on this project's minSdk does not guarantee, and a query that silently throws on older
     * devices would empty the history rather than tell anyone why.
     *
     * The preview is the last message's text, found with a correlated subquery keyed on the maximum seq.
     * It is O(rows) on an indexed column and runs once per list load, not per frame.
     */
    @Query(
        """
        SELECT c.id AS id, c.title AS title, c.updatedAt AS updatedAt, c.pinned AS pinned,
               COALESCE((
                   SELECT text FROM assistant_message m
                   WHERE m.conversationId = c.id
                   ORDER BY m.seq DESC LIMIT 1
               ), '') AS preview,
               COALESCE((
                   SELECT COUNT(*) FROM assistant_message m2 WHERE m2.conversationId = c.id
               ), 0) AS messageCount
        FROM assistant_conversation c
        ORDER BY c.pinned DESC, c.updatedAt DESC
        """,
    )
    fun summaries(): Flow<List<ConversationSummaryRow>>

    @Query("SELECT * FROM assistant_conversation WHERE id = :id")
    suspend fun conversation(id: String): ConversationEntity?

    /**
     * The id of the most recently touched conversation.
     *
     * `LIMIT 1` rather than reading the whole list: this runs when the panel opens, and the panel opening
     * should not wait on a scan of a hundred conversations.
     */
    @Query("SELECT id FROM assistant_conversation ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestId(): String?

    @Query("SELECT * FROM assistant_message WHERE conversationId = :id ORDER BY seq ASC")
    suspend fun messages(id: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("UPDATE assistant_conversation SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, title: String, now: Long)

    @Query("UPDATE assistant_conversation SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("UPDATE assistant_conversation SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("DELETE FROM assistant_message WHERE conversationId = :id")
    suspend fun deleteMessages(id: String)

    @Query("DELETE FROM assistant_conversation WHERE id = :id")
    suspend fun deleteConversation(id: String)

    /**
     * Ids of the conversations that may be trimmed, oldest first.
     *
     * Pinned rows are excluded here rather than filtered by the caller, so "pinned is never trimmed" is a
     * property of the query rather than of every call site remembering to check.
     */
    @Query(
        "SELECT id FROM assistant_conversation WHERE pinned = 0 " +
            "ORDER BY updatedAt DESC LIMIT -1 OFFSET :keep",
    )
    suspend fun trimmableIds(keep: Int): List<String>
}

@Database(
    entities = [ConversationEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AssistantDatabase : RoomDatabase() {
    abstract fun assistantDao(): AssistantDao
}

/** A conversation as the history list needs it. */
data class ConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val pinned: Boolean,
    /** First line of the last message, for the row's preview. Blank when nothing was said. */
    val preview: String,
    val messageCount: Int,
)

/** The projection [AssistantDao.summaries] returns; mapped to [ConversationSummary] by the store. */
data class ConversationSummaryRow(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val pinned: Boolean,
    val preview: String,
    val messageCount: Int,
)

/**
 * Where conversations live.
 *
 * An interface, so [AgentSession] can be given an in-memory fake in tests: the session must persist on
 * every turn, and a test that needs Room to assert on turn bookkeeping would be testing Room.
 */
interface AssistantStore {
    /** Creates a conversation and returns its id. */
    suspend fun create(title: String, model: String, endpoint: String): String

    /** Writes a message, inserting or replacing by id. */
    suspend fun save(conversationId: String, message: TurnMessage, seq: Int)

    /** The history list, most recently touched first with pinned rows on top. */
    fun conversations(): Flow<List<ConversationSummary>>

    /**
     * The conversation a freshly opened panel should show: the most recently touched one.
     *
     * Null when nothing has been stored yet.
     */
    suspend fun latestId(): String?

    /** Every message of one conversation, oldest first. */
    suspend fun load(conversationId: String): List<TurnMessage>

    suspend fun rename(conversationId: String, title: String)

    suspend fun setPinned(conversationId: String, pinned: Boolean)

    /** Deletes a conversation and its messages. */
    suspend fun delete(conversationId: String)

    /** Drops the oldest unpinned conversations beyond [keep]. */
    suspend fun trim(keep: Int)
}

/**
 * Serialises a message's blocks.
 *
 * A DTO layer rather than annotations on [TurnBlock]: the domain type is a sealed interface used by the
 * renderer, and making it carry wire names would tie the schema to the UI. It also keeps the format
 * readable if it is ever exported — `{"type":"step",...}` means something to a human.
 */
internal object ConversationCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    private data class StepDto(
        val tool: String = "",
        val subject: String = "",
        val purpose: String = "",
        val detail: String = "",
        val finished: Boolean = false,
        val isError: Boolean = false,
        val fullArguments: String = "",
        val fullResult: String = "",
    )

    @Serializable
    private data class BlockDto(
        /** `reasoning`, `step` or `text`. */
        val type: String,
        val text: String = "",
        val elapsedMs: Long = 0L,
        val finished: Boolean = false,
        val step: StepDto? = null,
    )

    /**
     * How much of a tool result is stored.
     *
     * A `read_file` can be 256KB. Persistence exists so a conversation can be re-read later, not so its
     * output can be replayed, and an unbounded column would take a few hundred turns to make the database
     * hundreds of megabytes. The dialog states plainly when it is showing a truncated copy.
     */
    const val MAX_STORED_RESULT_CHARS = 16 * 1024

    const val TRUNCATION_MARKER = "\n…[truncated for storage]"

    fun encode(blocks: List<TurnBlock>): String {
        val dtos = blocks.map { block ->
            when (block) {
                is TurnBlock.Reasoning -> BlockDto(
                    type = "reasoning",
                    text = block.text,
                    elapsedMs = block.elapsedMs,
                    finished = block.finished,
                )

                is TurnBlock.Step -> BlockDto(
                    type = "step",
                    step = StepDto(
                        tool = block.step.tool,
                        subject = block.step.subject,
                        purpose = block.step.purpose,
                        detail = block.step.detail,
                        finished = block.step.finished,
                        isError = block.step.isError,
                        fullArguments = block.step.fullArguments,
                        fullResult = clamp(block.step.fullResult),
                    ),
                )

                is TurnBlock.Text -> BlockDto(type = "text", text = block.text)
            }
        }
        val encoded: List<BlockDto> = dtos
        return json.encodeToString(ListSerializer(BlockDto.serializer()), encoded)
    }

    fun decode(raw: String): List<TurnBlock> {
        if (raw.isBlank()) return emptyList()
        val dtos = runCatching {
            json.decodeFromString(ListSerializer(BlockDto.serializer()), raw)
        }.getOrNull() ?: return emptyList()
        return dtos.mapNotNull { dto ->
            when (dto.type) {
                "reasoning" -> TurnBlock.Reasoning(
                    text = dto.text,
                    elapsedMs = dto.elapsedMs,
                    finished = dto.finished,
                )

                "step" -> dto.step?.let { step ->
                    TurnBlock.Step(
                        TurnStep(
                            tool = step.tool,
                            subject = step.subject,
                            purpose = step.purpose,
                            detail = step.detail,
                            finished = step.finished,
                            isError = step.isError,
                            fullArguments = step.fullArguments,
                            fullResult = step.fullResult,
                        ),
                    )
                }

                "text" -> TurnBlock.Text(dto.text)
                // An unknown block type is skipped rather than failing the whole message: a conversation
                // written by a later version should still open, minus the part this version cannot draw.
                else -> null
            }
        }
    }

    private fun clamp(text: String): String =
        if (text.length <= MAX_STORED_RESULT_CHARS) {
            text
        } else {
            text.take(MAX_STORED_RESULT_CHARS) + TRUNCATION_MARKER
        }
}

/** The Room-backed store. */
class RoomAssistantStore(
    private val dao: AssistantDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : AssistantStore {

    /** How many unpinned conversations are kept. */
    private val maxConversations = 100

    override suspend fun create(title: String, model: String, endpoint: String): String {
        val id = java.util.UUID.randomUUID().toString()
        val now = clock()
        dao.upsertConversation(
            ConversationEntity(
                id = id,
                title = title.take(40).ifBlank { "新会话" },
                createdAt = now,
                updatedAt = now,
                model = model,
                endpoint = endpoint,
            ),
        )
        return id
    }

    override suspend fun save(conversationId: String, message: TurnMessage, seq: Int) {
        val now = clock()
        dao.upsertMessage(
            MessageEntity(
                id = message.id,
                conversationId = conversationId,
                seq = seq,
                role = message.role,
                text = message.text,
                blocksJson = ConversationCodec.encode(message.blocks),
                reasoningChars = message.reasoningChars,
                reasoningMs = message.reasoningMs,
                createdAt = now,
            ),
        )
        // Touching the parent on every write is what makes "most recently used" mean that.
        dao.touch(conversationId, now)
    }

    override fun conversations(): Flow<List<ConversationSummary>> =
        dao.summaries().map { rows ->
            rows.map {
                ConversationSummary(
                    id = it.id,
                    title = it.title,
                    updatedAt = it.updatedAt,
                    pinned = it.pinned,
                    preview = it.preview,
                    messageCount = it.messageCount,
                )
            }
        }

    override suspend fun latestId(): String? = dao.latestId()

    override suspend fun load(conversationId: String): List<TurnMessage> =
        dao.messages(conversationId).map { entity ->
            TurnMessage(
                id = entity.id,
                role = entity.role,
                text = entity.text,
                blocks = ConversationCodec.decode(entity.blocksJson),
                reasoningChars = entity.reasoningChars,
                reasoningMs = entity.reasoningMs,
            )
        }

    override suspend fun rename(conversationId: String, title: String) {
        if (title.isBlank()) return
        dao.rename(conversationId, title.take(40), clock())
    }

    override suspend fun setPinned(conversationId: String, pinned: Boolean) {
        dao.setPinned(conversationId, pinned)
    }

    override suspend fun delete(conversationId: String) {
        dao.deleteMessages(conversationId)
        dao.deleteConversation(conversationId)
    }

    override suspend fun trim(keep: Int) {
        val limit = if (keep > 0) keep else maxConversations
        dao.trimmableIds(limit).forEach { id ->
            dao.deleteMessages(id)
            dao.deleteConversation(id)
        }
    }
}

/** Opens the assistant database. */
object AssistantDatabaseFactory {

    @Volatile
    private var instance: AssistantDatabase? = null

    fun get(context: Context): AssistantDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AssistantDatabase::class.java,
                // Its own file rather than sharing termux_profiles.db: the two have unrelated schemas and
                // a migration in one would otherwise be able to wedge the other.
                "assistant.db",
            )
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }

    fun store(context: Context): AssistantStore =
        RoomAssistantStore(
            get(context).assistantDao(),
            clock = System::currentTimeMillis,
        )
}

/** Runs a store call off the main thread. */
internal suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
