package com.example.data

import android.content.Context
import com.example.R
import com.example.media.MediaCodecUtils
import com.example.media.PreparedVideo
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

class ChatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val directoryCache = ConcurrentHashMap<String, DirectoryProfile>()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    // --- USER PROFILE & FRIEND DISCOVERY ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Cross-user profile observation forbidden." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureInitialProfile(
        displayNameFallback: String,
        emailFallback: String
    ): Result<UserProfile> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val existing = userRef.get().await()
            if (existing.exists()) {
                val parsed = existing.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (parsed != null) return Result.success(parsed)
            }

            val cleanName = displayNameFallback.trim().take(50).ifBlank { "ChatSync User" }
            val defaultHandle = ("user_" + uid.take(6).lowercase()).replace(Regex("[^a-z0-9_]"), "")
            val userPayload = mapOf(
                "userId" to uid,
                "displayName" to cleanName,
                "email" to emailFallback.trim().take(150),
                "chatHandle" to defaultHandle,
                "bio" to "Hey there! I'm on ChatSync.",
                "statusText" to "Available",
                "statusEmoji" to "⚡",
                "avatarColorHex" to "#00E5B8",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            userRef.set(userPayload).await()

            val dirRef = db.collection("directory").document(uid)
            val dirPayload = mapOf(
                "userId" to uid,
                "displayName" to cleanName,
                "chatHandle" to defaultHandle,
                "bio" to "Hey there! I'm on ChatSync.",
                "statusText" to "Available",
                "statusEmoji" to "⚡",
                "avatarColorHex" to "#00E5B8",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            dirRef.set(dirPayload).await()

            val handleRef = db.collection("handle_lookup").document(defaultHandle)
            val handleDoc = handleRef.get().await()
            if (!handleDoc.exists()) {
                handleRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to cleanName,
                        "avatarColorHex" to "#00E5B8",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val created = userRef.get().await().toObject(
                UserProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: UserProfile(userId = uid, displayName = cleanName, chatHandle = defaultHandle)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        currentProfile: UserProfile,
        displayName: String,
        phoneNumber: String,
        chatHandle: String,
        bio: String,
        statusText: String,
        statusEmoji: String,
        avatarColorHex: String,
        avatarBase64: String?
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            check(uid == currentProfile.userId || currentProfile.userId.isBlank())
            val cleanName = displayName.trim().take(50)
            require(cleanName.isNotEmpty()) { "Display name cannot be empty." }

            val normalizedPhone = MediaCodecUtils.normalizePhone(phoneNumber)
            val newPhoneHash = if (normalizedPhone.length >= 7) {
                MediaCodecUtils.sha256Hex(normalizedPhone)
            } else ""

            val sanitizedHandle = MediaCodecUtils.sanitizeHandle(chatHandle).take(30)
            if (sanitizedHandle.isNotEmpty() && sanitizedHandle.length < 3) {
                throw IllegalArgumentException("Handle must be at least 3 characters (letters, numbers, _).")
            }

            // Check handle availability if changed
            if (sanitizedHandle.isNotEmpty() && sanitizedHandle != currentProfile.chatHandle) {
                val existingHandle = db.collection("handle_lookup").document(sanitizedHandle).get().await()
                if (existingHandle.exists() && existingHandle.getString("userId") != uid) {
                    throw IllegalArgumentException("Handle @$sanitizedHandle is already taken.")
                }
            }

            val userRef = db.collection("users").document(uid)
            docPath = userRef.path
            val userUpdates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "phoneNumber" to normalizedPhone.take(30),
                "phoneHash" to newPhoneHash,
                "chatHandle" to sanitizedHandle,
                "bio" to bio.trim().take(200),
                "statusText" to statusText.trim().take(80),
                "statusEmoji" to statusEmoji.trim().take(16).ifBlank { "⚡" },
                "avatarColorHex" to avatarColorHex.take(16),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (avatarBase64 != null) {
                userUpdates["avatarBase64"] = avatarBase64.take(300_000)
            }
            userRef.update(userUpdates).await()

            val dirRef = db.collection("directory").document(uid)
            val dirUpdates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "chatHandle" to sanitizedHandle,
                "bio" to bio.trim().take(200),
                "statusText" to statusText.trim().take(80),
                "statusEmoji" to statusEmoji.trim().take(16).ifBlank { "⚡" },
                "avatarColorHex" to avatarColorHex.take(16),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (avatarBase64 != null) {
                dirUpdates["avatarBase64"] = avatarBase64.take(300_000)
            }
            val dirSnap = dirRef.get().await()
            if (dirSnap.exists()) {
                dirRef.update(dirUpdates).await()
            } else {
                dirUpdates["userId"] = uid
                dirUpdates["createdAt"] = FieldValue.serverTimestamp()
                dirRef.set(dirUpdates).await()
            }

            // Sync phone_lookup
            if (currentProfile.phoneHash.isNotBlank() && currentProfile.phoneHash != newPhoneHash) {
                runCatching {
                    db.collection("phone_lookup").document(currentProfile.phoneHash).delete().await()
                }
            }
            if (newPhoneHash.isNotBlank()) {
                val phoneRef = db.collection("phone_lookup").document(newPhoneHash)
                val phoneSnap = phoneRef.get().await()
                if (phoneSnap.exists() && phoneSnap.getString("userId") == uid) {
                    phoneRef.update(
                        mapOf(
                            "displayName" to cleanName,
                            "avatarColorHex" to avatarColorHex.take(16),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else if (!phoneSnap.exists()) {
                    phoneRef.set(
                        mapOf(
                            "userId" to uid,
                            "displayName" to cleanName,
                            "avatarColorHex" to avatarColorHex.take(16),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            // Sync handle_lookup
            if (currentProfile.chatHandle.isNotBlank() && currentProfile.chatHandle != sanitizedHandle) {
                runCatching {
                    db.collection("handle_lookup").document(currentProfile.chatHandle).delete().await()
                }
            }
            if (sanitizedHandle.isNotBlank()) {
                val handleRef = db.collection("handle_lookup").document(sanitizedHandle)
                val handleSnap = handleRef.get().await()
                if (handleSnap.exists() && handleSnap.getString("userId") == uid) {
                    handleRef.update(
                        mapOf(
                            "displayName" to cleanName,
                            "avatarColorHex" to avatarColorHex.take(16),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else if (!handleSnap.exists()) {
                    handleRef.set(
                        mapOf(
                            "userId" to uid,
                            "displayName" to cleanName,
                            "avatarColorHex" to avatarColorHex.take(16),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            directoryCache.remove(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun findFriendByPhoneOrHandle(query: String): Result<DirectoryProfile?> {
        return try {
            val uid = requireUserId()
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return Result.success(null)

            var foundUid: String? = null

            // 1. Try phone lookup if query looks like a phone number (contains >= 7 digits)
            val normalizedPhone = MediaCodecUtils.normalizePhone(trimmed)
            if (normalizedPhone.count { it.isDigit() } >= 7) {
                val hash = MediaCodecUtils.sha256Hex(normalizedPhone)
                val snap = db.collection("phone_lookup").document(hash).get().await()
                if (snap.exists()) {
                    foundUid = snap.getString("userId")
                }
                // Also try without '+' or with '+' variations if user entered local/international format
                if (foundUid == null && !normalizedPhone.startsWith("+")) {
                    val altHash = MediaCodecUtils.sha256Hex("+$normalizedPhone")
                    val altSnap = db.collection("phone_lookup").document(altHash).get().await()
                    if (altSnap.exists()) foundUid = altSnap.getString("userId")
                } else if (foundUid == null && normalizedPhone.startsWith("+")) {
                    val altHash = MediaCodecUtils.sha256Hex(normalizedPhone.removePrefix("+"))
                    val altSnap = db.collection("phone_lookup").document(altHash).get().await()
                    if (altSnap.exists()) foundUid = altSnap.getString("userId")
                }
            }

            // 2. Try handle lookup
            if (foundUid == null) {
                val handle = MediaCodecUtils.sanitizeHandle(trimmed)
                if (handle.length >= 3) {
                    val snap = db.collection("handle_lookup").document(handle).get().await()
                    if (snap.exists()) {
                        foundUid = snap.getString("userId")
                    }
                }
            }

            if (foundUid == null || foundUid == uid) {
                return Result.success(null)
            }

            val profile = getDirectoryProfile(foundUid)
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "lookup")
            Result.failure(e)
        }
    }

    suspend fun getDirectoryProfile(userId: String): DirectoryProfile? {
        if (userId.isBlank()) return null
        directoryCache[userId]?.let { return it }
        return try {
            requireUserId()
            val snap = db.collection("directory").document(userId).get().await()
            val parsed = snap.toObject(
                DirectoryProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            if (parsed != null) directoryCache[userId] = parsed
            parsed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "directory/$userId")
            null
        }
    }

    // --- CHATS & GROUPS ---

    fun observeChats(userId: String): Flow<List<ChatRoom>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Cross-user chat list observation forbidden." }
        val path = "chats"
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastMessageAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeChatRoom(chatId: String): Flow<ChatRoom?> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId"
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        ChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun openOrCreateDirectChat(
        currentUser: UserProfile,
        partner: DirectoryProfile
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val ordered = listOf(uid, partner.userId).sorted()
        val chatId = "dm_${ordered[0]}_${ordered[1]}".take(128)
        val docRef = db.collection("chats").document(chatId)
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "type" to ChatType.DIRECT.raw,
                    "title" to "",
                    "description" to "",
                    "avatarColorHex" to partner.avatarColorHex.ifBlank { "#00E5B8" },
                    "createdBy" to uid,
                    "memberUids" to ordered,
                    "memberNames" to mapOf(
                        uid to currentUser.displayName.ifBlank { "Me" },
                        partner.userId to partner.displayName.ifBlank { "Friend" }
                    ),
                    "lastMessageText" to "Say hello on ChatSync!",
                    "lastMessageType" to MessageType.SYSTEM.raw,
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        currentUser: UserProfile,
        title: String,
        description: String,
        members: List<DirectoryProfile>,
        avatarColorHex: String
    ): Result<String> {
        var docPath = "chats"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(80)
            require(cleanTitle.isNotEmpty()) { "Group name is required." }

            val allMemberUids = (listOf(uid) + members.map { it.userId }).distinct().take(50)
            val memberNames = mutableMapOf(uid to currentUser.displayName.ifBlank { "Me" })
            members.forEach { member ->
                memberNames[member.userId] = member.displayName.ifBlank { "Friend" }
            }

            val docRef = db.collection("chats").document()
            docPath = docRef.path
            val payload = mapOf(
                "type" to ChatType.GROUP.raw,
                "title" to cleanTitle,
                "description" to description.trim().take(200),
                "avatarColorHex" to avatarColorHex.take(16),
                "createdBy" to uid,
                "memberUids" to allMemberUids,
                "memberNames" to memberNames,
                "lastMessageText" to "${currentUser.displayName} created group \"$cleanTitle\"",
                "lastMessageType" to MessageType.SYSTEM.raw,
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()

            val msgRef = docRef.collection("messages").document()
            msgRef.set(
                mapOf(
                    "chatId" to docRef.id,
                    "senderId" to uid,
                    "senderName" to currentUser.displayName.ifBlank { "ChatSync User" }.take(50),
                    "type" to MessageType.SYSTEM.raw,
                    "text" to "${currentUser.displayName} created the group",
                    "mediaDurationMs" to 0L,
                    "mediaChunkCount" to 0L,
                    "memberUids" to allMemberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addMemberToGroup(
        chat: ChatRoom,
        newMember: DirectoryProfile,
        addedByName: String
    ): Result<Unit> {
        var docPath = "chats/${chat.id}"
        return try {
            val uid = requireUserId()
            require(ChatType.fromRaw(chat.type) == ChatType.GROUP) { "Only groups support adding members." }
            if (newMember.userId in chat.memberUids) return Result.success(Unit)
            require(chat.memberUids.size < 50) { "Group has reached maximum 50 members." }

            val updatedUids = chat.memberUids + newMember.userId
            val updatedNames = chat.memberNames.toMutableMap().apply {
                put(newMember.userId, newMember.displayName.ifBlank { "Friend" })
            }
            val chatRef = db.collection("chats").document(chat.id)
            docPath = chatRef.path
            chatRef.update(
                mapOf(
                    "memberUids" to updatedUids,
                    "memberNames" to updatedNames,
                    "lastMessageText" to "${newMember.displayName} joined the group",
                    "lastMessageType" to MessageType.SYSTEM.raw,
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            chatRef.collection("messages").document().set(
                mapOf(
                    "chatId" to chat.id,
                    "senderId" to uid,
                    "senderName" to addedByName.ifBlank { "ChatSync User" }.take(50),
                    "type" to MessageType.SYSTEM.raw,
                    "text" to "$addedByName added ${newMember.displayName}",
                    "mediaDurationMs" to 0L,
                    "mediaChunkCount" to 0L,
                    "memberUids" to updatedUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- REAL-TIME MESSAGES & MEDIA ---

    fun observeMessages(chatId: String, userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Cross-user message observation forbidden." }
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun sendTextMessage(
        chat: ChatRoom,
        senderName: String,
        text: String
    ): Result<Unit> {
        val cleanText = text.trim().take(2000)
        if (cleanText.isEmpty()) return Result.success(Unit)
        return sendMessageInternal(
            chat = chat,
            senderName = senderName,
            type = MessageType.TEXT,
            text = cleanText,
            previewText = cleanText
        )
    }

    suspend fun sendPhotoMessage(
        chat: ChatRoom,
        senderName: String,
        caption: String,
        imageBase64: String
    ): Result<Unit> = sendMessageInternal(
        chat = chat,
        senderName = senderName,
        type = MessageType.PHOTO,
        text = caption.trim().take(2000),
        mediaBase64 = imageBase64,
        mediaMimeType = "image/jpeg",
        previewText = if (caption.isBlank()) "Photo" else "Photo: ${caption.trim()}"
    )

    suspend fun sendVoiceMessage(
        chat: ChatRoom,
        senderName: String,
        audioBase64: String,
        durationMs: Long
    ): Result<Unit> {
        val secs = (durationMs / 1000L).coerceAtLeast(1L)
        return sendMessageInternal(
            chat = chat,
            senderName = senderName,
            type = MessageType.VOICE,
            text = "",
            mediaBase64 = audioBase64,
            mediaMimeType = "audio/mp4",
            mediaDurationMs = durationMs.coerceIn(0L, 600_000L),
            previewText = "Voice note (0:${secs.toString().padStart(2, '0')})"
        )
    }

    suspend fun sendVideoMessage(
        chat: ChatRoom,
        senderName: String,
        caption: String,
        video: PreparedVideo
    ): Result<Unit> {
        val chatRef = db.collection("chats").document(chat.id)
        val msgRef = chatRef.collection("messages").document()
        return try {
            val uid = requireUserId()
            val cleanSender = senderName.trim().ifBlank { "ChatSync User" }.take(50)

            // Upload chunks before parent message so receivers never read incomplete chunks
            video.chunksBase64.forEachIndexed { idx, chunkData ->
                msgRef.collection("chunks").document("chunk_$idx").set(
                    mapOf(
                        "index" to idx.toLong(),
                        "dataBase64" to chunkData,
                        "senderId" to uid,
                        "memberUids" to chat.memberUids,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to cleanSender,
                "type" to MessageType.VIDEO.raw,
                "text" to caption.trim().take(2000),
                "mediaMimeType" to video.mimeType.take(60),
                "mediaDurationMs" to video.durationMs.coerceIn(0L, 600_000L),
                "mediaChunkCount" to video.chunksBase64.size.toLong(),
                "memberUids" to chat.memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (video.inlineBase64.isNotBlank()) {
                payload["mediaBase64"] = video.inlineBase64
            }
            if (video.thumbnailBase64.isNotBlank()) {
                payload["thumbnailBase64"] = video.thumbnailBase64
            }

            msgRef.set(payload).await()
            chatRef.update(
                mapOf(
                    "lastMessageText" to (if (caption.isBlank()) "Video" else "Video: ${caption.trim()}").take(500),
                    "lastMessageType" to MessageType.VIDEO.raw,
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun loadVideoBase64(chatId: String, message: ChatMessage): Result<String> {
        if (message.mediaBase64.isNotBlank()) return Result.success(message.mediaBase64)
        val path = "chats/$chatId/messages/${message.id}/chunks"
        return try {
            val uid = requireUserId()
            val snap = db.collection("chats").document(chatId)
                .collection("messages").document(message.id)
                .collection("chunks")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val chunks = snap.toObjects(MediaChunk::class.java).sortedBy { it.index }
            if (chunks.isEmpty()) {
                Result.failure(IllegalStateException("Video data not found."))
            } else {
                Result.success(chunks.joinToString("") { it.dataBase64 })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    private suspend fun sendMessageInternal(
        chat: ChatRoom,
        senderName: String,
        type: MessageType,
        text: String,
        mediaBase64: String? = null,
        mediaMimeType: String? = null,
        mediaDurationMs: Long = 0L,
        previewText: String
    ): Result<Unit> {
        val chatRef = db.collection("chats").document(chat.id)
        val msgRef = chatRef.collection("messages").document()
        return try {
            val uid = requireUserId()
            val cleanSender = senderName.trim().ifBlank { "ChatSync User" }.take(50)
            val payload = mutableMapOf<String, Any>(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to cleanSender,
                "type" to type.raw,
                "text" to text.take(2000),
                "mediaDurationMs" to mediaDurationMs,
                "mediaChunkCount" to 0L,
                "memberUids" to chat.memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!mediaBase64.isNullOrBlank()) payload["mediaBase64"] = mediaBase64
            if (!mediaMimeType.isNullOrBlank()) payload["mediaMimeType"] = mediaMimeType.take(60)

            msgRef.set(payload).await()
            chatRef.update(
                mapOf(
                    "lastMessageText" to previewText.take(500),
                    "lastMessageType" to type.raw,
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }
}
