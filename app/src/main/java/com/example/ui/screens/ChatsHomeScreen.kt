package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ChatRoom
import com.example.data.ChatType
import com.example.data.DirectoryProfile
import com.example.data.MessageType
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.ChatSyncAvatar
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ThemeQuickToggle
import com.example.ui.components.formatTimestampShort
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.ChatSyncViewModel
import com.example.ui.viewmodel.FriendLookupState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsHomeScreen(
    viewModel: ChatSyncViewModel,
    userProfileState: UiState<UserProfile?>,
    chatsState: UiState<List<ChatRoom>>,
    partnerProfiles: Map<String, DirectoryProfile>,
    lookupState: FriendLookupState,
    actionMessage: String?,
    isSaving: Boolean,
    themeMode: ThemeMode,
    onToggleTheme: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onOpenChat: (String) -> Unit,
    onCreateGroupClick: () -> Unit,
    onSignOut: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showFindFriendSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionMessage) {
        if (!actionMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(actionMessage)
            viewModel.clearActionMessage()
        }
    }

    val currentProfile = (userProfileState as? UiState.Success)?.data

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == 0) Icons.Filled.Forum else Icons.Outlined.Forum,
                            contentDescription = "Chats"
                        )
                    },
                    label = { Text("Chats") },
                    modifier = Modifier.testTag("nav_chats_tab")
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == 1) Icons.Filled.Groups else Icons.Outlined.Groups,
                            contentDescription = "Groups"
                        )
                    },
                    label = { Text("Groups") },
                    modifier = Modifier.testTag("nav_groups_tab")
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = {
                        Icon(
                            imageVector = if (selectedTab == 2) Icons.Filled.Person else Icons.Outlined.Person,
                            contentDescription = "Profile"
                        )
                    },
                    label = { Text("Profile") },
                    modifier = Modifier.testTag("nav_profile_tab")
                )
            }
        },
        floatingActionButton = {
            when (selectedTab) {
                0 -> ExtendedFloatingActionButton(
                    onClick = { showFindFriendSheet = true },
                    icon = { Icon(Icons.Filled.PersonSearch, contentDescription = null) },
                    text = { Text("New Chat") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("new_chat_fab")
                )
                1 -> ExtendedFloatingActionButton(
                    onClick = onCreateGroupClick,
                    icon = { Icon(Icons.Filled.GroupAdd, contentDescription = null) },
                    text = { Text("New Group") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("new_group_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (selectedTab == 2) {
                ProfileCustomizationScreen(
                    profileState = userProfileState,
                    themeMode = themeMode,
                    isSaving = isSaving,
                    onSetThemeMode = onSetThemeMode,
                    onSaveProfile = { name, phone, handle, bio, statusText, statusEmoji, colorHex, avatarB64 ->
                        if (currentProfile != null) {
                            viewModel.saveProfile(
                                currentProfile = currentProfile,
                                displayName = name,
                                phoneNumber = phone,
                                chatHandle = handle,
                                bio = bio,
                                statusText = statusText,
                                statusEmoji = statusEmoji,
                                avatarColorHex = colorHex,
                                avatarBase64 = avatarB64
                            )
                        }
                    },
                    onSignOut = onSignOut
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 700.dp)
                ) {
                    // Header Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (selectedTab == 1) "Groups" else "ChatSync",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (currentProfile != null) {
                                Text(
                                    text = "${currentProfile.statusEmoji} ${currentProfile.statusText.ifBlank { "Online" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ThemeQuickToggle(
                                themeMode = themeMode,
                                onToggle = onToggleTheme,
                                modifier = Modifier.testTag("theme_toggle_button")
                            )
                            if (currentProfile != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { selectedTab = 2 }
                                ) {
                                    ChatSyncAvatar(
                                        name = currentProfile.displayName,
                                        avatarBase64 = currentProfile.avatarBase64,
                                        accentColorHex = currentProfile.avatarColorHex,
                                        size = 42.dp
                                    )
                                }
                            }
                        }
                    }

                    // Search Bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search chats or friends...") },
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .testTag("search_chats_input")
                    )

                    // Phone setup prompt banner if phone not linked yet
                    if (currentProfile != null && currentProfile.phoneNumber.isBlank()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { selectedTab = 2 }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Phone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Add your phone number",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Let friends on other phones find and message you by phone number.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(10.dp))
                    }

                    // Active Friends Strip (only on Chats tab when partners exist)
                    if (selectedTab == 0 && partnerProfiles.isNotEmpty() && currentProfile != null) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(partnerProfiles.values.toList(), key = { it.userId }) { partner ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(66.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            viewModel.openDirectChat(currentProfile, partner, onOpenChat)
                                        }
                                        .padding(vertical = 4.dp)
                                ) {
                                    ChatSyncAvatar(
                                        name = partner.displayName,
                                        avatarBase64 = partner.avatarBase64,
                                        accentColorHex = partner.avatarColorHex,
                                        statusEmoji = partner.statusEmoji,
                                        size = 54.dp
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = partner.displayName.substringBefore(" "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Chats / Groups List
                    when (chatsState) {
                        is UiState.Loading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        is UiState.Error -> {
                            EmptyStateCard(
                                icon = Icons.Filled.ChatBubble,
                                title = "Unable to sync chats",
                                subtitle = chatsState.message
                            )
                        }
                        is UiState.Success -> {
                            val filtered = chatsState.data.filter { room ->
                                val matchesTab = if (selectedTab == 1) {
                                    ChatType.fromRaw(room.type) == ChatType.GROUP
                                } else true
                                val title = room.resolveTitle(viewModel.currentUserId)
                                val matchesQuery = searchQuery.isBlank() ||
                                    title.contains(searchQuery, ignoreCase = true) ||
                                    room.lastMessageText.contains(searchQuery, ignoreCase = true)
                                matchesTab && matchesQuery
                            }

                            if (filtered.isEmpty()) {
                                EmptyStateCard(
                                    icon = if (selectedTab == 1) Icons.Filled.Groups else Icons.Filled.ChatBubble,
                                    title = if (selectedTab == 1) "No group chats yet" else "Start your first conversation",
                                    subtitle = if (selectedTab == 1) {
                                        "Create a group to share photos, videos, and voice notes with multiple friends."
                                    } else {
                                        "Tap New Chat and search your friend by their phone number or @handle."
                                    },
                                    actionLabel = if (selectedTab == 1) "Create Group" else "Find Friend",
                                    onAction = {
                                        if (selectedTab == 1) onCreateGroupClick()
                                        else showFindFriendSheet = true
                                    }
                                )
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 6.dp,
                                        bottom = 96.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(filtered, key = { it.id }) { room ->
                                        val partnerUid = room.partnerUid(viewModel.currentUserId)
                                        val partner = partnerUid?.let { partnerProfiles[it] }
                                        ChatListItemCard(
                                            room = room,
                                            currentUserId = viewModel.currentUserId,
                                            partner = partner,
                                            onClick = { onOpenChat(room.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFindFriendSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var friendQuery by rememberSaveable { mutableStateOf("") }

        ModalBottomSheet(
            onDismissRequest = {
                showFindFriendSheet = false
                viewModel.resetLookup()
            },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Find a Friend on ChatSync",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Enter your friend's phone number (e.g. +919876543210) or their @handle.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (currentProfile != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Your Shareable Info",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Handle: @${currentProfile.chatHandle.ifBlank { "not set" }}  •  Phone: ${currentProfile.phoneNumber.ifBlank { "not linked" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = friendQuery,
                    onValueChange = { friendQuery = it },
                    label = { Text("Phone number or @handle") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("friend_lookup_input")
                )

                Button(
                    onClick = { viewModel.searchFriend(friendQuery) },
                    enabled = friendQuery.isNotBlank() && lookupState !is FriendLookupState.Searching,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("search_friend_button")
                ) {
                    if (lookupState is FriendLookupState.Searching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Search Friend")
                    }
                }

                when (lookupState) {
                    is FriendLookupState.Found -> {
                        val found = lookupState.profile
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ChatSyncAvatar(
                                    name = found.displayName,
                                    avatarBase64 = found.avatarBase64,
                                    accentColorHex = found.avatarColorHex,
                                    statusEmoji = found.statusEmoji,
                                    size = 50.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = found.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "@${found.chatHandle} • ${found.statusText}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (currentProfile != null) {
                                            viewModel.openDirectChat(currentProfile, found) { chatId ->
                                                showFindFriendSheet = false
                                                viewModel.resetLookup()
                                                onOpenChat(chatId)
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("start_direct_chat_button")
                                ) {
                                    Text("Chat")
                                }
                            }
                        }
                    }
                    FriendLookupState.NotFound -> {
                        Text(
                            text = "No friend found with that phone number or handle. Make sure they signed into ChatSync and saved their phone/handle in Profile.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is FriendLookupState.Error -> {
                        Text(
                            text = lookupState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    else -> {}
                }

                OutlinedButton(
                    onClick = {
                        showFindFriendSheet = false
                        viewModel.resetLookup()
                        onCreateGroupClick()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Or Create a Group Chat")
                }
            }
        }
    }
}

@Composable
private fun ChatListItemCard(
    room: ChatRoom,
    currentUserId: String,
    partner: DirectoryProfile?,
    onClick: () -> Unit
) {
    val isGroup = ChatType.fromRaw(room.type) == ChatType.GROUP
    val title = room.resolveTitle(currentUserId)
    val lastType = MessageType.fromRaw(room.lastMessageType)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("chat_item_${room.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ChatSyncAvatar(
                name = title,
                avatarBase64 = partner?.avatarBase64 ?: room.avatarBase64,
                accentColorHex = partner?.avatarColorHex ?: room.avatarColorHex,
                statusEmoji = if (isGroup) "👥" else partner?.statusEmoji,
                isGroup = isGroup,
                size = 54.dp
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = formatTimestampShort(room.lastMessageAt ?: room.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when (lastType) {
                        MessageType.PHOTO -> Icon(
                            Icons.Filled.Photo,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        MessageType.VIDEO -> Icon(
                            Icons.Filled.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(15.dp)
                        )
                        MessageType.VOICE -> Icon(
                            Icons.Filled.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        else -> {}
                    }
                    Text(
                        text = room.lastMessageText.ifBlank { "Tap to start chatting" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
