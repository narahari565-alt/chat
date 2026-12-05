package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.signOutUser
import com.example.data.ChatRepository
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsHomeScreen
import com.example.ui.screens.CreateGroupScreen
import com.example.ui.theme.ChatSyncTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.ChatRoomViewModel
import com.example.ui.viewmodel.ChatSyncViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val themePrefs = remember(context) { ThemePreferences(context.applicationContext) }
            val themeMode by themePrefs.themeModeFlow.collectAsStateWithLifecycle(initialValue = ThemeMode.DARK)

            ChatSyncTheme(themeMode = themeMode) {
                ChatSyncRoot(
                    themeMode = themeMode,
                    onSetThemeMode = { mode ->
                        scope.launch { themePrefs.setThemeMode(mode) }
                    },
                    onToggleTheme = {
                        val next = if (themeMode == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK
                        scope.launch { themePrefs.setThemeMode(next) }
                    }
                )
            }
        }
    }
}

@Composable
private fun ChatSyncRoot(
    themeMode: ThemeMode,
    onSetThemeMode: (ThemeMode) -> Unit,
    onToggleTheme: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedChatSyncApp(
                currentUserId = uid,
                initialName = user.displayName ?: "ChatSync User",
                initialEmail = user.email ?: "",
                themeMode = themeMode,
                onSetThemeMode = onSetThemeMode,
                onToggleTheme = onToggleTheme
            )
        }
    }
}

@Composable
private fun AuthenticatedChatSyncApp(
    currentUserId: String,
    initialName: String,
    initialEmail: String,
    themeMode: ThemeMode,
    onSetThemeMode: (ThemeMode) -> Unit,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val navController = rememberNavController()

    val chatSyncViewModel: ChatSyncViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ChatSyncViewModel(ChatRepository(db), currentUserId)
            }
        }
    )

    LaunchedEffect(currentUserId) {
        chatSyncViewModel.ensureInitialProfile(initialName, initialEmail)
    }

    val userProfileState by chatSyncViewModel.userProfile.collectAsStateWithLifecycle()
    val chatsState by chatSyncViewModel.chats.collectAsStateWithLifecycle()
    val partnerProfiles by chatSyncViewModel.partnerProfiles.collectAsStateWithLifecycle()
    val lookupState by chatSyncViewModel.lookupState.collectAsStateWithLifecycle()
    val actionMessage by chatSyncViewModel.actionMessage.collectAsStateWithLifecycle()
    val isSaving by chatSyncViewModel.isSaving.collectAsStateWithLifecycle()

    val currentProfile = (userProfileState as? UiState.Success)?.data
    val currentUserName = currentProfile?.displayName?.ifBlank { initialName } ?: initialName

    NavHost(
        navController = navController,
        startDestination = "chats"
    ) {
        composable("chats") {
            ChatsHomeScreen(
                viewModel = chatSyncViewModel,
                userProfileState = userProfileState,
                chatsState = chatsState,
                partnerProfiles = partnerProfiles,
                lookupState = lookupState,
                actionMessage = actionMessage,
                isSaving = isSaving,
                themeMode = themeMode,
                onToggleTheme = onToggleTheme,
                onSetThemeMode = onSetThemeMode,
                onOpenChat = { chatId ->
                    navController.navigate("chat/$chatId")
                },
                onCreateGroupClick = {
                    navController.navigate("new_group")
                },
                onSignOut = {
                    signOutUser(credentialManager, scope)
                }
            )
        }

        composable("new_group") {
            CreateGroupScreen(
                viewModel = chatSyncViewModel,
                currentProfile = currentProfile,
                lookupState = lookupState,
                knownPartners = partnerProfiles.values.toList(),
                isSaving = isSaving,
                onBack = { navController.popBackStack() },
                onGroupCreated = { chatId ->
                    navController.navigate("chat/$chatId") {
                        popUpTo("new_group") { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = "chat/{chatId}",
            arguments = listOf(navArgument("chatId") { type = NavType.StringType })
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
            val roomViewModel: ChatRoomViewModel = viewModel(
                key = "$currentUserId:$chatId",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        ChatRoomViewModel(ChatRepository(db), chatId, currentUserId)
                    }
                }
            )

            val roomState by roomViewModel.chatRoom.collectAsStateWithLifecycle()
            val messagesState by roomViewModel.messages.collectAsStateWithLifecycle()
            val isSendingMedia by roomViewModel.isSendingMedia.collectAsStateWithLifecycle()
            val errorBanner by roomViewModel.errorBanner.collectAsStateWithLifecycle()

            ChatDetailScreen(
                viewModel = roomViewModel,
                chatRoomState = roomState,
                messagesState = messagesState,
                isSendingMedia = isSendingMedia,
                errorBanner = errorBanner,
                currentUserName = currentUserName,
                partnerProfiles = partnerProfiles,
                themeMode = themeMode,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
