package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.GoogleAuthHelper
import com.example.auth.GoogleAuthHelper.authStateFlow
import com.example.data.local.AccessibilityPrefs
import com.example.data.local.AccessibilityPrefsStore
import com.example.data.local.JagaOrangTuaDatabase
import com.example.data.remote.FirestoreFamilyRepository
import com.example.security.DeepLinkValidator
import com.example.security.KeystoreCryptoManager
import com.example.ui.screens.AccountSystemTab
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.FamilyInvitesTab
import com.example.ui.screens.HomeCheckInTab
import com.example.ui.screens.RemindersGuardianTab
import com.example.ui.screens.SosHelpTab
import com.example.ui.theme.JagaOrangTuaTheme
import com.example.viewmodel.JagaOrangTuaViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class JagaTab(
    val key: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Kabar", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder),
    FAMILY("family", "Keluarga", Icons.Filled.Groups, Icons.Outlined.Groups),
    REMINDERS("reminders", "Pengingat", Icons.Filled.Alarm, Icons.Outlined.Alarm),
    SOS("sos", "SOS", Icons.Filled.Warning, Icons.Outlined.WarningAmber),
    ACCOUNT("account", "Akun", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle)
}

class MainActivity : ComponentActivity() {
    private var pendingTabState = mutableStateOf<String?>(null)
    private var pendingInviteIdState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefsStore = remember(applicationContext) { AccessibilityPrefsStore(applicationContext) }
            val accessibilityPrefs by prefsStore.prefsFlow.collectAsStateWithLifecycle(
                initialValue = AccessibilityPrefs()
            )
            JagaOrangTuaTheme(largeText = accessibilityPrefs.largeTextEnabled) {
                JagaOrangTuaRoot(
                    requestedTabKey = pendingTabState.value,
                    deepLinkInviteId = pendingInviteIdState.value,
                    onConsumeIntent = {
                        pendingTabState.value = null
                        pendingInviteIdState.value = null
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val tabExtra = intent.getStringExtra(EXTRA_OPEN_TAB)
        if (!tabExtra.isNullOrBlank()) {
            pendingTabState.value = tabExtra
        }
        val uri = intent.data
        if (uri != null) {
            val inviteId = DeepLinkValidator.extractValidInviteId(
                scheme = uri.scheme,
                host = uri.host,
                pathSegments = uri.pathSegments
            )
            if (inviteId != null) {
                pendingInviteIdState.value = inviteId
                pendingTabState.value = JagaTab.FAMILY.key
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }
}

@Composable
fun JagaOrangTuaRoot(
    requestedTabKey: String?,
    deepLinkInviteId: String?,
    onConsumeIntent: () -> Unit
) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { /* Reactive authStateFlow updates automatically */ })
    } else {
        key(user.uid) {
            AuthenticatedJagaShell(
                currentUserId = user.uid,
                displayName = user.displayName ?: "Keluarga",
                email = user.email ?: "",
                requestedTabKey = requestedTabKey,
                deepLinkInviteId = deepLinkInviteId,
                onConsumeIntent = onConsumeIntent
            )
        }
    }
}

@Composable
private fun AuthenticatedJagaShell(
    currentUserId: String,
    displayName: String,
    email: String,
    requestedTabKey: String?,
    deepLinkInviteId: String?,
    onConsumeIntent: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: JagaOrangTuaViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val firestore = FirebaseFirestore.getInstance(dbId)
                val dao = JagaOrangTuaDatabase.getInstance(app).dao()
                JagaOrangTuaViewModel(
                    appContext = app,
                    dao = dao,
                    firestoreRepo = FirestoreFamilyRepository(firestore),
                    cryptoManager = KeystoreCryptoManager(),
                    currentUserId = currentUserId,
                    initialDisplayName = displayName,
                    initialEmail = email
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by remember { mutableStateOf(JagaTab.HOME) }

    LaunchedEffect(requestedTabKey, deepLinkInviteId) {
        if (!requestedTabKey.isNullOrBlank()) {
            JagaTab.entries.firstOrNull { it.key == requestedTabKey }?.let { activeTab = it }
        }
        if (!deepLinkInviteId.isNullOrBlank()) {
            viewModel.setDeepLinkedInvite(deepLinkInviteId)
        }
        if (requestedTabKey != null || deepLinkInviteId != null) {
            onConsumeIntent()
        }
    }

    // BackHandler returns secondary tabs to Home tab cleanly
    BackHandler(enabled = activeTab != JagaTab.HOME) {
        activeTab = JagaTab.HOME
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        JagaTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.key}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        JagaTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_rail_${tab.key}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Live Status / Error Banners
                        if (uiState.statusBanner.isNotBlank()) {
                            BannerCard(
                                text = uiState.statusBanner,
                                isError = false,
                                onDismiss = { viewModel.clearBanners() }
                            )
                        }
                        if (uiState.errorBanner.isNotBlank()) {
                            BannerCard(
                                text = uiState.errorBanner,
                                isError = true,
                                onDismiss = { viewModel.clearBanners() }
                            )
                        }

                        when (activeTab) {
                            JagaTab.HOME -> HomeCheckInTab(
                                state = uiState,
                                onSendUpdate = { relId, kind, msg, due ->
                                    viewModel.sendFamilyUpdate(relId, kind, msg, due)
                                },
                                onSyncNow = { viewModel.flushOutboxNow(silentIfEmpty = false) },
                                onDiscardOutbox = { viewModel.discardLocalOutbox() },
                                onOpenSosTab = { activeTab = JagaTab.SOS },
                                onOpenFamilyTab = { activeTab = JagaTab.FAMILY }
                            )
                            JagaTab.FAMILY -> FamilyInvitesTab(
                                state = uiState,
                                onCreateInvite = { role, code ->
                                    viewModel.createFamilyInvite(role, code)
                                },
                                onRespondInvite = { invite, accept ->
                                    viewModel.respondToInvite(invite, accept)
                                },
                                onCancelInvite = { inviteId ->
                                    viewModel.cancelInvite(inviteId)
                                },
                                onSeverRelation = { relId ->
                                    viewModel.severRelation(relId)
                                },
                                onQrInviteScanned = { inviteId ->
                                    viewModel.setDeepLinkedInvite(inviteId)
                                }
                            )
                            JagaTab.REMINDERS -> RemindersGuardianTab(
                                state = uiState,
                                onSaveReminderSettings = { m, meal, med ->
                                    viewModel.updateReminderSettings(m, meal, med)
                                },
                                onConfirmReminderSlot = { slot ->
                                    viewModel.confirmReminderSlot(slot)
                                },
                                onSetGuardianEnabled = { en, pUid, pName, bUid, bName, tz ->
                                    viewModel.setGuardianEnabled(en, pUid, pName, bUid, bName, tz)
                                },
                                onAcknowledgeGuardian = { parentUid ->
                                    viewModel.acknowledgeGuardian(parentUid)
                                }
                            )
                            JagaTab.SOS -> SosHelpTab(
                                state = uiState,
                                onSendConfirmedSos = { pUid, bUid, note ->
                                    viewModel.sendConfirmedSos(pUid, bUid, note)
                                },
                                onResolveSos = { eventId, status ->
                                    viewModel.resolveSos(eventId, status)
                                },
                                onRefreshSos = { viewModel.flushOutboxNow(silentIfEmpty = false) }
                            )
                            JagaTab.ACCOUNT -> AccountSystemTab(
                                state = uiState,
                                onSaveProfile = { nick, mode, phone ->
                                    viewModel.saveProfile(nick, mode, phone)
                                },
                                onSignOut = {
                                    GoogleAuthHelper.signOut(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onBeforeSignOut = { viewModel.clearLocalSessionForSignOut() }
                                    )
                                },
                                onRunReliabilityCheck = { viewModel.runSystemReliabilityCheck() },
                                onGenerateEncryptedBackup = { viewModel.generateEncryptedBackup() },
                                onRestoreEncryptedBackup = { cipher ->
                                    viewModel.verifyAndRestoreEncryptedBackup(cipher)
                                },
                                onEraseAccount = { phrase ->
                                    scope.launch {
                                        val res = viewModel.eraseAccountAndAllData(phrase)
                                        if (res.isSuccess) {
                                            GoogleAuthHelper.signOut(credentialManager, scope)
                                        }
                                    }
                                },
                                onWidgetPreviewCheckIn = { asParent ->
                                    val (kind, msg) = if (asParent) {
                                        "checkin_ok" to "Saya sehat & baik-baik saja (uji 1 sentuhan Widget)."
                                    } else {
                                        "greeting" to "Halo, semoga sehat dan bahagia hari ini (uji 1 sentuhan Widget Anak)."
                                    }
                                    viewModel.sendFamilyUpdate(
                                        relationId = null,
                                        kind = kind,
                                        message = msg,
                                        dueAtMillis = 0L
                                    )
                                },
                                onToggleLargeText = { viewModel.setLargeTextEnabled(it) },
                                onToggleVoiceFeedback = { viewModel.setVoiceFeedbackEnabled(it) },
                                onTestVoiceFeedback = { viewModel.testVoiceFeedback() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BannerCard(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    Surface(
        color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Tutup pemberitahuan",
                    tint = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}
