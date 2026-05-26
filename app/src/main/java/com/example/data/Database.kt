package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "chat_messages")
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val sender: String, // "user" or "assistant"
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "device_actions")
data class DeviceAction(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val command: String,
    val resolvedAction: String, // e.g., "LAUNCH_APP", "VOLUME_ADJUST", "MUTE", "SPEAK_OUT", "SYSTEM_CHECK"
    val parametersString: String,
    val executionLog: String,
    val isFulfilled: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface AssistantDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun getAllMessages(): Flow<List<ChatMessage>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessage)

    @Query("DELETE FROM chat_messages")
    suspend fun clearChat()

    @Query("SELECT * FROM device_actions ORDER BY timestamp DESC")
    fun getAllActions(): Flow<List<DeviceAction>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAction(action: DeviceAction)

    @Query("DELETE FROM device_actions")
    suspend fun clearActions()
}

@Database(entities = [ChatMessage::class, DeviceAction::class], version = 1, exportSchema = false)
abstract class AssistantDatabase : RoomDatabase() {
    abstract fun assistantDao(): AssistantDao
}
