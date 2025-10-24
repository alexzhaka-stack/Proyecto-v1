package com.example.chatgpttoken

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [Message::class], version = 2)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
}
