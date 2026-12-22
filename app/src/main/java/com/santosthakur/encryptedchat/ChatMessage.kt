package com.santosthakur.encryptedchat

/** One row in the chat history. */
data class ChatMessage(
    val text: String,
    val isOutgoing: Boolean,
    val timestampMillis: Long = System.currentTimeMillis()
)
