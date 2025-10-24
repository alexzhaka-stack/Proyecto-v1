package com.example.chatgpttoken

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "messages")
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val text: String,
    val response: String,
    val timestamp: Long = System.currentTimeMillis(),  // 🔹 Hora en milisegundos
    val messageNumber: Int
)
