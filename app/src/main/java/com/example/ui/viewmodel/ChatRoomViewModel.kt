package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatMessage
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.UiState
import com.example.data.unwrapFirestoreError
import com.example.media.MediaCodecUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class ChatRoomViewModel(
    private val repository: ChatRepository,
    val chatId: String,
    val currentUserId: String
) : ViewModel() {

    val chatRoom: StateFlow<UiState<ChatRoom?>> = repository.observeChatRoom(chatId)
        .map<ChatRoom?, UiState<ChatRoom?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            emit(UiState.Error(root.message ?: "Failed to load chat room"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val messages: StateFlow<UiState<List<ChatMessage>>> = repository.observeMessages(chatId, currentUserId)
        .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            emit(UiState.Error(root.message ?: "Failed to observe messages"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _isSendingMedia = MutableStateFlow(false)
    val isSendingMedia: StateFlow<Boolean> = _isSendingMedia.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    fun sendText(chat: ChatRoom, senderName: String, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val res = repository.sendTextMessage(chat, senderName, text)
            res.onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to send message" }
        }
    }

    fun sendPhoto(context: Context, uri: Uri, chat: ChatRoom, senderName: String, caption: String = "") {
        viewModelScope.launch {
            _isSendingMedia.value = true
            val compressed = MediaCodecUtils.compressImageToBase64(context, uri)
            compressed.onSuccess { base64 ->
                val res = repository.sendPhotoMessage(chat, senderName, caption, base64)
                res.onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to send photo" }
            }.onFailure { err ->
                _errorBanner.value = err.localizedMessage ?: "Could not process photo"
            }
            _isSendingMedia.value = false
        }
    }

    fun sendVideo(context: Context, uri: Uri, chat: ChatRoom, senderName: String, caption: String = "") {
        viewModelScope.launch {
            _isSendingMedia.value = true
            val prepared = MediaCodecUtils.prepareVideoForUpload(context, uri)
            prepared.onSuccess { video ->
                val res = repository.sendVideoMessage(chat, senderName, caption, video)
                res.onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to send video" }
            }.onFailure { err ->
                _errorBanner.value = err.localizedMessage ?: "Could not process video"
            }
            _isSendingMedia.value = false
        }
    }

    fun sendVoiceNote(chat: ChatRoom, senderName: String, audioBase64: String, durationMs: Long) {
        viewModelScope.launch {
            _isSendingMedia.value = true
            val res = repository.sendVoiceMessage(chat, senderName, audioBase64, durationMs)
            res.onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to send voice note" }
            _isSendingMedia.value = false
        }
    }

    fun addMemberByQuery(
        chat: ChatRoom,
        query: String,
        addedByName: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val lookup = repository.findFriendByPhoneOrHandle(query)
            lookup.onSuccess { profile ->
                if (profile == null) {
                    onResult(false, "No ChatSync user found for \"$query\"")
                } else {
                    val addRes = repository.addMemberToGroup(chat, profile, addedByName)
                    addRes.onSuccess {
                        onResult(true, "${profile.displayName} added to group!")
                    }.onFailure { err ->
                        onResult(false, err.localizedMessage ?: "Failed to add member")
                    }
                }
            }.onFailure { err ->
                onResult(false, err.localizedMessage ?: "Lookup error")
            }
        }
    }

    fun loadVideoFile(
        context: Context,
        message: ChatMessage,
        onReady: (File) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            val base64Res = repository.loadVideoBase64(chatId, message)
            base64Res.onSuccess { b64 ->
                val fileRes = MediaCodecUtils.writeBase64ToCacheFile(
                    context = context,
                    fileName = "vid_${message.id}.mp4",
                    base64 = b64
                )
                fileRes.onSuccess(onReady).onFailure {
                    onError(it.localizedMessage ?: "Cannot decode video")
                }
            }.onFailure {
                onError(it.localizedMessage ?: "Failed to download video")
            }
        }
    }

    fun clearError() {
        _errorBanner.value = null
    }
}
