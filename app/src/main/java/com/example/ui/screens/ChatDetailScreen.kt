package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatType
import com.example.data.DirectoryProfile
import com.example.data.UiState
import com.example.media.VoiceNotePlayer
import com.example.media.VoiceNoteRecorder
import com.example.ui.components.ChatMessageBubble
import com.example.ui.components.ChatSyncAvatar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FullscreenPhotoDialog
import com.example.ui.components.VideoPlayerDialog
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.CoralPulse
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.ChatRoomViewModel
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    viewModel: ChatRoomViewModel,
    chatRoomState: UiState<ChatRoom?>,
    messagesState: UiState<List<ChatMessage>>,
    isSendingMedia: Boolean,
    errorBanner: String?,
    currentUserName: String,
    partnerProfiles: Map<String, DirectoryProfile>,
    themeMode: ThemeMode,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    var messageText by rememberSaveable { mutableStateOf("") }
    var previewPhoto by remember { mutableStateOf<Bitmap?>(null) }

    var showVideoDialog by remember { mutableStateOf(false) }
    var videoFile by remember { mutableStateOf<File?>(null) }
    var isVideoLoading by remember { mutableStateOf(false) }
    var videoError by remember { mutableStateOf<String?>(null) }

    var showAddMemberDialog by remember { mutableStateOf(false) }
    var addMemberQuery by remember { mutableStateOf("") }
    var addMemberFeedback by remember { mutableStateOf<String?>(null) }

    // Voice Recording & Playback
    val recorder = remember(context) { VoiceNoteRecorder(context) }
    val player = remember(context) { VoiceNotePlayer(context) }
    var isRecording by remember { mutableStateOf(false) }
    var recordElapsedMs by remember { mutableLongStateOf(0L) }
    var recordAmplitude by remember { mutableIntStateOf(0) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }
    var playingProgress by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        onDispose {
            recorder.cancel()
            player.stop()
        }
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            recordElapsedMs = recorder.elapsedMs()
            recordAmplitude = recorder.currentAmplitude()
            delay(120L)
        }
    }

    LaunchedEffect(playingMessageId) {
        while (playingMessageId != null) {
            playingProgress = player.progressFraction()
            delay(150L)
        }
        playingProgress = 0f
    }

    LaunchedEffect(errorBanner) {
        if (!errorBanner.isNullOrBlank()) {
            snackbarHostState.showSnackbar(errorBanner)
            viewModel.clearError()
        }
    }

    val room = (chatRoomState as? UiState.Success)?.data
    val messagesList = (messagesState as? UiState.Success)?.data ?: emptyList()

    LaunchedEffect(messagesList.size) {
        if (messagesList.isNotEmpty()) {
            listState.animateScrollToItem(messagesList.lastIndex)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && room != null) {
            viewModel.sendPhoto(context, uri, room, currentUserName, messageText)
            messageText = ""
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && room != null) {
            viewModel.sendVideo(context, uri, room, currentUserName, messageText)
            messageText = ""
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            recorder.start()
                .onSuccess { isRecording = true }
                .onFailure { addMemberFeedback = it.localizedMessage }
        } else {
            addMemberFeedback = "Microphone permission is needed to record voice notes."
        }
    }

    LaunchedEffect(addMemberFeedback) {
        val msg = addMemberFeedback
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            addMemberFeedback = null
        }
    }

    val isGroup = room != null && ChatType.fromRaw(room.type) == ChatType.GROUP
    val partner = room?.partnerUid(viewModel.currentUserId)?.let { partnerProfiles[it] }
    val roomTitle = room?.resolveTitle(viewModel.currentUserId) ?: "Chat"

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ChatSyncAvatar(
                            name = roomTitle,
                            avatarBase64 = partner?.avatarBase64 ?: room?.avatarBase64 ?: "",
                            accentColorHex = partner?.avatarColorHex ?: room?.avatarColorHex ?: "#00E5B8",
                            statusEmoji = if (isGroup) "👥" else partner?.statusEmoji,
                            isGroup = isGroup,
                            size = 40.dp
                        )
                        Column {
                            Text(
                                text = roomTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    isGroup -> "${room?.memberUids?.size ?: 1} members"
                                    partner != null -> partner.statusText.ifBlank { "@${partner.chatHandle}" }
                                    else -> "Real-time sync"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (isGroup) {
                        IconButton(
                            onClick = { showAddMemberDialog = true },
                            modifier = Modifier.testTag("add_group_member_button")
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = "Add member to group")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
        ) {
            if (isSendingMedia) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Box(modifier = Modifier.weight(1f)) {
                when (messagesState) {
                    is UiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        EmptyStateCard(
                            icon = Icons.Filled.ChatBubble,
                            title = "Could not load messages",
                            subtitle = messagesState.message
                        )
                    }
                    is UiState.Success -> {
                        if (messagesList.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Filled.ChatBubble,
                                title = "Say hello!",
                                subtitle = "Send a message, photo, short video, or voice note in real time."
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(messagesList, key = { it.id }) { msg ->
                                    ChatMessageBubble(
                                        message = msg,
                                        isOutgoing = msg.senderId == viewModel.currentUserId,
                                        showSenderName = isGroup,
                                        isDarkTheme = isDark,
                                        isPlayingVoice = playingMessageId == msg.id,
                                        voiceProgress = if (playingMessageId == msg.id) playingProgress else 0f,
                                        onImageClick = { bmp -> previewPhoto = bmp },
                                        onVideoClick = { clicked ->
                                            videoFile = null
                                            videoError = null
                                            isVideoLoading = true
                                            showVideoDialog = true
                                            viewModel.loadVideoFile(
                                                context = context,
                                                message = clicked,
                                                onReady = { file ->
                                                    videoFile = file
                                                    isVideoLoading = false
                                                },
                                                onError = { err ->
                                                    videoError = err
                                                    isVideoLoading = false
                                                }
                                            )
                                        },
                                        onVoiceToggle = { clicked ->
                                            val isNowPlaying = player.playOrToggle(
                                                messageId = clicked.id,
                                                base64Audio = clicked.mediaBase64,
                                                onCompletion = { playingMessageId = null },
                                                onError = { err ->
                                                    playingMessageId = null
                                                    addMemberFeedback = err
                                                }
                                            )
                                            playingMessageId = if (isNowPlaying) clicked.id else null
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRecording) {
                    RecordingComposerBar(
                        elapsedMs = recordElapsedMs,
                        amplitude = recordAmplitude,
                        onCancel = {
                            recorder.cancel()
                            isRecording = false
                        },
                        onSend = {
                            val res = recorder.stopAndEncode()
                            isRecording = false
                            res.onSuccess { (b64, duration) ->
                                if (room != null) {
                                    viewModel.sendVoiceNote(room, currentUserName, b64, duration)
                                }
                            }.onFailure { err ->
                                addMemberFeedback = err.localizedMessage ?: "Recording failed"
                            }
                        }
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = room != null && !isSendingMedia,
                            modifier = Modifier.testTag("photo_picker_button")
                        ) {
                            Icon(
                                Icons.Filled.PhotoLibrary,
                                contentDescription = "Send photo",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        IconButton(
                            onClick = {
                                videoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            enabled = room != null && !isSendingMedia,
                            modifier = Modifier.testTag("video_picker_button")
                        ) {
                            Icon(
                                Icons.Filled.Videocam,
                                contentDescription = "Send video",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }

                        OutlinedTextField(
                            value = messageText,
                            onValueChange = { messageText = it.take(2000) },
                            placeholder = { Text("Message...") },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_input")
                        )

                        if (messageText.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        if (room != null) {
                                            viewModel.sendText(room, currentUserName, messageText)
                                            messageText = ""
                                        }
                                    },
                                    modifier = Modifier.testTag("send_message_button")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send message",
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            recorder.start()
                                                .onSuccess { isRecording = true }
                                                .onFailure { addMemberFeedback = it.localizedMessage }
                                        } else {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    enabled = room != null && !isSendingMedia,
                                    modifier = Modifier.testTag("voice_record_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Mic,
                                        contentDescription = "Record voice note",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewPhoto?.let { bmp ->
        FullscreenPhotoDialog(bitmap = bmp, onDismiss = { previewPhoto = null })
    }

    if (showVideoDialog) {
        VideoPlayerDialog(
            videoFile = videoFile,
            isLoading = isVideoLoading,
            errorText = videoError,
            onDismiss = { showVideoDialog = false }
        )
    }

    if (showAddMemberDialog && room != null) {
        AlertDialog(
            onDismissRequest = { showAddMemberDialog = false },
            title = { Text("Add Member to Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter your friend's phone number or @handle:")
                    OutlinedTextField(
                        value = addMemberQuery,
                        onValueChange = { addMemberQuery = it },
                        placeholder = { Text("+919876543210 or @handle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addMemberByQuery(room, addMemberQuery, currentUserName) { ok, msg ->
                            addMemberFeedback = msg
                            if (ok) {
                                addMemberQuery = ""
                                showAddMemberDialog = false
                            }
                        }
                    },
                    enabled = addMemberQuery.isNotBlank()
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemberDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun RecordingComposerBar(
    elapsedMs: Long,
    amplitude: Int,
    onCancel: () -> Unit,
    onSend: () -> Unit
) {
    val norm = (amplitude / 18000f).coerceIn(0.15f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconButton(onClick = onCancel, modifier = Modifier.testTag("cancel_voice_button")) {
            Icon(Icons.Filled.Delete, contentDescription = "Cancel recording", tint = CoralPulse)
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(CoralPulse)
                )
                Text(
                    text = "Recording ${formatDurationMs(elapsedMs)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(0.4f, 0.8f, 1f, 0.65f, 0.9f).forEach { mult ->
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height((8 + 18 * norm * mult).dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        ) {
            IconButton(onClick = onSend, modifier = Modifier.testTag("send_voice_button")) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send voice note",
                    tint = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}
