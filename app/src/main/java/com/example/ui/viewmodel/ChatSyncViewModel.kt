package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.ChatType
import com.example.data.DirectoryProfile
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.unwrapFirestoreError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface FriendLookupState {
    data object Idle : FriendLookupState
    data object Searching : FriendLookupState
    data class Found(val profile: DirectoryProfile) : FriendLookupState
    data object NotFound : FriendLookupState
    data class Error(val message: String) : FriendLookupState
}

class ChatSyncViewModel(
    private val repository: ChatRepository,
    val currentUserId: String
) : ViewModel() {

    val userProfile: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            emit(UiState.Error(root.message ?: "Failed to load profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val chats: StateFlow<UiState<List<ChatRoom>>> = repository.observeChats(currentUserId)
        .map<List<ChatRoom>, UiState<List<ChatRoom>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreError(error)
            emit(UiState.Error(root.message ?: "Failed to load chats"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private val _partnerProfiles = MutableStateFlow<Map<String, DirectoryProfile>>(emptyMap())
    val partnerProfiles: StateFlow<Map<String, DirectoryProfile>> = _partnerProfiles.asStateFlow()

    private val _lookupState = MutableStateFlow<FriendLookupState>(FriendLookupState.Idle)
    val lookupState: StateFlow<FriendLookupState> = _lookupState.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    init {
        viewModelScope.launch {
            chats.collect { state ->
                if (state is UiState.Success) {
                    val partnerIds = state.data
                        .filter { ChatType.fromRaw(it.type) == ChatType.DIRECT }
                        .mapNotNull { it.partnerUid(currentUserId) }
                        .distinct()
                    val missing = partnerIds.filter { !_partnerProfiles.value.containsKey(it) }
                    if (missing.isNotEmpty()) {
                        val loaded = mutableMapOf<String, DirectoryProfile>()
                        missing.forEach { uid ->
                            repository.getDirectoryProfile(uid)?.let { loaded[uid] = it }
                        }
                        if (loaded.isNotEmpty()) {
                            _partnerProfiles.value = _partnerProfiles.value + loaded
                        }
                    }
                }
            }
        }
    }

    fun ensureInitialProfile(displayName: String, email: String) {
        viewModelScope.launch {
            val result = repository.ensureInitialProfile(displayName, email)
            result.onFailure {
                _actionMessage.value = it.localizedMessage ?: "Failed to initialize profile"
            }
        }
    }

    fun saveProfile(
        currentProfile: UserProfile,
        displayName: String,
        phoneNumber: String,
        chatHandle: String,
        bio: String,
        statusText: String,
        statusEmoji: String,
        avatarColorHex: String,
        avatarBase64: String?,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.updateProfile(
                currentProfile = currentProfile,
                displayName = displayName,
                phoneNumber = phoneNumber,
                chatHandle = chatHandle,
                bio = bio,
                statusText = statusText,
                statusEmoji = statusEmoji,
                avatarColorHex = avatarColorHex,
                avatarBase64 = avatarBase64
            )
            _isSaving.value = false
            result.onSuccess {
                _actionMessage.value = "Profile updated!"
                onSaved()
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to save profile"
            }
        }
    }

    fun searchFriend(query: String) {
        if (query.isBlank()) {
            _lookupState.value = FriendLookupState.Idle
            return
        }
        viewModelScope.launch {
            _lookupState.value = FriendLookupState.Searching
            val result = repository.findFriendByPhoneOrHandle(query)
            result.onSuccess { profile ->
                _lookupState.value = if (profile != null) {
                    _partnerProfiles.value = _partnerProfiles.value + (profile.userId to profile)
                    FriendLookupState.Found(profile)
                } else {
                    FriendLookupState.NotFound
                }
            }.onFailure { err ->
                _lookupState.value = FriendLookupState.Error(
                    err.localizedMessage ?: "Lookup failed"
                )
            }
        }
    }

    fun resetLookup() {
        _lookupState.value = FriendLookupState.Idle
    }

    fun openDirectChat(
        currentProfile: UserProfile,
        partner: DirectoryProfile,
        onOpened: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.openOrCreateDirectChat(currentProfile, partner)
            _isSaving.value = false
            result.onSuccess { chatId ->
                onOpened(chatId)
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Could not start chat"
            }
        }
    }

    fun createGroupChat(
        currentProfile: UserProfile,
        title: String,
        description: String,
        members: List<DirectoryProfile>,
        avatarColorHex: String,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.createGroupChat(
                currentUser = currentProfile,
                title = title,
                description = description,
                members = members,
                avatarColorHex = avatarColorHex
            )
            _isSaving.value = false
            result.onSuccess { chatId ->
                onCreated(chatId)
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Could not create group"
            }
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }
}
