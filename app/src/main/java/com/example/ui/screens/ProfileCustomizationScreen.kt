package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.media.MediaCodecUtils
import com.example.ui.components.ChatSyncAvatar
import com.example.ui.components.parseHexColor
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.launch

private val AVATAR_SWATCHES = listOf(
    "#00E5B8",
    "#4DA6FF",
    "#FF6B6B",
    "#FFB74D",
    "#A78BFA",
    "#F472B6"
)

private val STATUS_EMOJIS = listOf("⚡", "🔥", "🎧", "✨", "🚀", "☕", "🎮", "💬")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileCustomizationScreen(
    profileState: UiState<UserProfile?>,
    themeMode: ThemeMode,
    isSaving: Boolean,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSaveProfile: (
        displayName: String,
        phoneNumber: String,
        chatHandle: String,
        bio: String,
        statusText: String,
        statusEmoji: String,
        avatarColorHex: String,
        avatarBase64: String?
    ) -> Unit,
    onInviteFriends: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val profile = (profileState as? UiState.Success)?.data
    if (profile == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    var displayName by remember(profile.userId) { mutableStateOf(profile.displayName) }
    var phoneNumber by remember(profile.userId) { mutableStateOf(profile.phoneNumber) }
    var chatHandle by remember(profile.userId) { mutableStateOf(profile.chatHandle) }
    var bio by remember(profile.userId) { mutableStateOf(profile.bio) }
    var statusText by remember(profile.userId) { mutableStateOf(profile.statusText) }
    var statusEmoji by remember(profile.userId) { mutableStateOf(profile.statusEmoji.ifBlank { "⚡" }) }
    var avatarColorHex by remember(profile.userId) { mutableStateOf(profile.avatarColorHex.ifBlank { "#00E5B8" }) }
    var pendingAvatarBase64 by remember(profile.userId) { mutableStateOf<String?>(null) }
    var avatarError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(profile) {
        if (displayName.isBlank()) displayName = profile.displayName
        if (phoneNumber.isBlank()) phoneNumber = profile.phoneNumber
        if (chatHandle.isBlank()) chatHandle = profile.chatHandle
        if (bio.isBlank()) bio = profile.bio
        if (statusText.isBlank()) statusText = profile.statusText
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = MediaCodecUtils.compressAvatarToBase64(context, uri)
                res.onSuccess { b64 ->
                    pendingAvatarBase64 = b64
                    avatarError = null
                }.onFailure { err ->
                    avatarError = err.localizedMessage ?: "Failed to load photo"
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 620.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Customize Profile",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Avatar Preview Card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .testTag("avatar_picker_button")
                ) {
                    ChatSyncAvatar(
                        name = displayName.ifBlank { "ChatSync" },
                        avatarBase64 = pendingAvatarBase64 ?: profile.avatarBase64,
                        accentColorHex = avatarColorHex,
                        statusEmoji = statusEmoji,
                        size = 96.dp
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = "Change profile photo",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "Tap avatar to upload photo • Choose ring color",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (avatarError != null) {
                    Text(
                        text = avatarError ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // Accent Ring Color Swatches
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AVATAR_SWATCHES.forEach { hex ->
                        val swatchColor = parseHexColor(hex)
                        val selected = avatarColorHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .then(
                                    if (selected) Modifier.border(3.dp, Color.White, CircleShape)
                                    else Modifier
                                )
                                .clickable { avatarColorHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected color",
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Theme Mode Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Appearance & Dark Mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = themeMode == ThemeMode.DARK,
                        onClick = { onSetThemeMode(ThemeMode.DARK) },
                        label = { Text("Dark") },
                        leadingIcon = {
                            Icon(Icons.Filled.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = themeMode == ThemeMode.LIGHT,
                        onClick = { onSetThemeMode(ThemeMode.LIGHT) },
                        label = { Text("Light") },
                        leadingIcon = {
                            Icon(Icons.Filled.LightMode, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = themeMode == ThemeMode.SYSTEM,
                        onClick = { onSetThemeMode(ThemeMode.SYSTEM) },
                        label = { Text("Auto") },
                        leadingIcon = {
                            Icon(Icons.Filled.SettingsBrightness, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Status Mood Emoji Strip
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Status Mood",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    STATUS_EMOJIS.forEach { emoji ->
                        val selected = statusEmoji == emoji
                        Surface(
                            shape = CircleShape,
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { statusEmoji = emoji }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = statusText,
                    onValueChange = { statusText = it.take(80) },
                    label = { Text("Custom status") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Identity & Phone Details
        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it.take(50) },
            label = { Text("Display Name") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_name_input")
        )

        OutlinedTextField(
            value = phoneNumber,
            onValueChange = { phoneNumber = it.take(24) },
            label = { Text("Phone Number (for friend lookup)") },
            placeholder = { Text("+919876543210") },
            leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_phone_input")
        )

        OutlinedTextField(
            value = chatHandle,
            onValueChange = { chatHandle = it.take(30) },
            label = { Text("ChatSync Handle") },
            leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("profile_handle_input")
        )

        OutlinedTextField(
            value = bio,
            onValueChange = { bio = it.take(200) },
            label = { Text("Bio") },
            maxLines = 3,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                onSaveProfile(
                    displayName,
                    phoneNumber,
                    chatHandle,
                    bio,
                    statusText,
                    statusEmoji,
                    avatarColorHex,
                    pendingAvatarBase64
                )
            },
            enabled = displayName.isNotBlank() && !isSaving,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("save_profile_button")
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Save Profile Changes")
            }
        }

        OutlinedButton(
            onClick = onInviteFriends,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("invite_friends_profile_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Invite Friends to ChatSync")
        }

        OutlinedButton(
            onClick = onSignOut,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("sign_out_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Sign Out")
        }

        Spacer(Modifier.height(24.dp))
    }
}
