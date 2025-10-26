package com.example.chatgpttoken

import androidx.room.*

@Dao
interface MessageDao {
    @Insert
    suspend fun insertMessage(message: Message)

    @Query("SELECT * FROM messages ORDER BY id ASC")
    suspend fun getAllMessages(): List<Message>

    // 🗑️ NUEVO: elimina todos los mensajes del historial
    @Query("DELETE FROM messages")
    suspend fun clearAllMessages()
}
