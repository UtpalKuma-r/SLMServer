package com.lotech.slmserver.ui

data class ChatMessage(
    val sender: String, // "User" or "Server"
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)
