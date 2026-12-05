package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MessageType(val raw: String) {
    TEXT("text"),
    PHOTO("photo"),
    VIDEO("video"),
    VOICE("voice"),
    SYSTEM("system");

    companion object {
        fun fromRaw(raw: String): MessageType =
            entries.firstOrNull { it.raw == raw } ?: TEXT
    }
}

enum class ChatType(val raw: String) {
    DIRECT("direct"),
    GROUP("group");

    companion object {
        fun fromRaw(raw: String): ChatType =
            entries.firstOrNull { it.raw == raw } ?: DIRECT
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val phoneHash: String = "",
    val chatHandle: String = "",
    val bio: String = "",
    val statusText: String = "",
    val statusEmoji: String = "⚡",
    val avatarColorHex: String = "#00E5B8",
    val avatarBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectoryProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val chatHandle: String = "",
    val bio: String = "",
    val statusText: String = "",
    val statusEmoji: String = "⚡",
    val avatarColorHex: String = "#00E5B8",
    val avatarBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LookupEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val avatarColorHex: String = "#00E5B8",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val type: String = "direct",
    val title: String = "",
    val description: String = "",
    val avatarColorHex: String = "#00E5B8",
    val avatarBase64: String = "",
    val createdBy: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val lastMessageText: String = "",
    val lastMessageType: String = "text",
    val lastMessageSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolveTitle(currentUserId: String): String {
        if (ChatType.fromRaw(type) == ChatType.GROUP) {
            return title.ifBlank { "Group Chat" }
        }
        val partnerUid = memberUids.firstOrNull { it != currentUserId }
        return if (partnerUid != null) {
            memberNames[partnerUid]?.ifBlank { null } ?: title.ifBlank { "Friend" }
        } else {
            title.ifBlank { "Saved Notes" }
        }
    }

    fun partnerUid(currentUserId: String): String? =
        if (ChatType.fromRaw(type) == ChatType.DIRECT) {
            memberUids.firstOrNull { it != currentUserId }
        } else null
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val type: String = "text",
    val text: String = "",
    val mediaBase64: String = "",
    val thumbnailBase64: String = "",
    val mediaMimeType: String = "",
    val mediaDurationMs: Long = 0L,
    val mediaChunkCount: Long = 0L,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MediaChunk(
    @DocumentId val id: String = "",
    val index: Long = 0L,
    val dataBase64: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)
