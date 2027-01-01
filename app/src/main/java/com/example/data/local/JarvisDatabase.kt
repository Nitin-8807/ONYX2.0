package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversation_logs")
data class ConversationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val companionName: String,
    val prompt: String,
    val response: String,
    val dslScript: String,
    val safetyBadge: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "saved_macros")
data class SavedMacroEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val triggerPhrase: String,
    val dslScript: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "learned_memories")
data class LearnedMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topic: String,
    val fact: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Dao
interface ConversationLogDao {
    @Query("SELECT * FROM conversation_logs ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<ConversationLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ConversationLogEntity): Long

    @Query("DELETE FROM conversation_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM conversation_logs")
    suspend fun clearAll()
}

@Dao
interface SavedMacroDao {
    @Query("SELECT * FROM saved_macros ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<SavedMacroEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(macro: SavedMacroEntity): Long

    @Query("DELETE FROM saved_macros WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM saved_macros")
    suspend fun count(): Int
}

@Dao
interface LearnedMemoryDao {
    @Query("SELECT * FROM learned_memories ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<LearnedMemoryEntity>>

    @Query("SELECT * FROM learned_memories ORDER BY createdAtMillis DESC")
    suspend fun getAllSnapshot(): List<LearnedMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: LearnedMemoryEntity): Long

    @Query("DELETE FROM learned_memories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM learned_memories")
    suspend fun clearAll()
}

@Database(
    entities = [ConversationLogEntity::class, SavedMacroEntity::class, LearnedMemoryEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun conversationLogDao(): ConversationLogDao
    abstract fun savedMacroDao(): SavedMacroDao
    abstract fun learnedMemoryDao(): LearnedMemoryDao

    companion object {
        @Volatile
        private var INSTANCE: JarvisDatabase? = null

        fun getInstance(context: Context): JarvisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "onyx.db",
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
