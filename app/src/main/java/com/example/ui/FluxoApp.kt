package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.signOutUser
import com.example.data.FinanceAiService
import com.example.data.FinanceRepository
import com.example.model.FinancialTransaction
import com.example.model.UiState
import com.example.ui.components.TransactionEditorSheet
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BalanceDashboardScreen
import com.example.ui.screens.ChatAssistantScreen
import com.example.ui.screens.LedgerScreen
import com.example.viewmodel.FinanceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

enum class FluxoTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    BALANCE(
        route = "balance",
        labelRes = R.string.nav_balance,
        selectedIcon = Icons.Rounded.Analytics,
        unselectedIcon = Icons.Outlined.Analytics,
        testTag = "nav_balance_tab"
    ),
    CHAT(
        route = "chat",
        labelRes = R.string.nav_chat,
        selectedIcon = Icons.Rounded.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        testTag = "nav_chat_tab"
    ),
    LEDGER(
        route = "ledger",
        labelRes = R.string.nav_ledger,
        selectedIcon = Icons.AutoMirrored.Rounded.ReceiptLong,
        unselectedIcon = Icons.AutoMirrored.Outlined.ReceiptLong,
        testTag = "nav_ledger_tab"
    )
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = auth.currentUser }
        )
    } else {
        val uid = user.uid
        val displayName = user.displayName?.split(" ")?.firstOrNull().orEmpty()
        key(uid) {
            AuthenticatedFluxoShell(
                currentUserId = uid,
                userFirstName = displayName
            )
        }
    }
}

@Composable
private fun AuthenticatedFluxoShell(
    currentUserId: String,
    userFirstName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: FinanceViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                FinanceViewModel(
                    repository = FinanceRepository(db),
                    aiService = FinanceAiService(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val transactionsState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val summary by viewModel.summaryState.collectAsStateWithLifecycle()
    val selectedMonthKey by viewModel.selectedMonthKey.collectAsStateWithLifecycle()
    val chatProcessing by viewModel.chatProcessing.collectAsStateWithLifecycle()
    val deepAnalysisState by viewModel.deepAnalysisState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    var currentTab by rememberSaveable { mutableStateOf(FluxoTab.BALANCE) }
    var editingTransaction by remember { mutableStateOf<FinancialTransaction?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }

    // Support back button returning from secondary tabs to Balance tab
    if (currentTab != FluxoTab.BALANCE) {
        BackHandler {
            currentTab = FluxoTab.BALANCE
        }
    }

    val transactionsById = remember(transactionsState) {
        (transactionsState as? UiState.Success)?.data?.associateBy { it.id }.orEmpty()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        FluxoTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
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
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        FluxoTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 840.dp)
                            .fillMaxSize()
                    ) {
                        when (currentTab) {
                            FluxoTab.BALANCE -> {
                                BalanceDashboardScreen(
                                    userName = userFirstName,
                                    transactionsState = transactionsState,
                                    summary = summary,
                                    selectedMonthKey = selectedMonthKey,
                                    deepAnalysisState = deepAnalysisState,
                                    onSelectMonth = viewModel::selectMonth,
                                    onOpenChat = { currentTab = FluxoTab.CHAT },
                                    onOpenLedger = { currentTab = FluxoTab.LEDGER },
                                    onRunDeepDiagnosis = { viewModel.runDeepBalanceDiagnosis() },
                                    onEditTransaction = { tx -> editingTransaction = tx },
                                    onSignOut = {
                                        signOutUser(
                                            credentialManager = credentialManager,
                                            scope = scope
                                        )
                                    }
                                )
                            }

                            FluxoTab.CHAT -> {
                                ChatAssistantScreen(
                                    messagesState = messagesState,
                                    transactionsById = transactionsById,
                                    processingState = chatProcessing,
                                    onSendMessage = viewModel::sendNaturalMessage,
                                    onDismissError = viewModel::dismissChatError,
                                    onClearHistory = viewModel::clearChatHistory,
                                    onEditTransaction = { tx -> editingTransaction = tx }
                                )
                            }

                            FluxoTab.LEDGER -> {
                                LedgerScreen(
                                    transactionsState = transactionsState,
                                    availableMonths = summary.availableMonths,
                                    selectedMonthKey = selectedMonthKey,
                                    onSelectMonth = viewModel::selectMonth,
                                    onAddTransactionClick = { showCreateSheet = true },
                                    onEditTransaction = { tx -> editingTransaction = tx }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet || editingTransaction != null) {
        TransactionEditorSheet(
            existing = editingTransaction,
            onDismiss = {
                showCreateSheet = false
                editingTransaction = null
            },
            onSave = viewModel::saveTransaction,
            onDelete = viewModel::deleteTransaction
        )
    }
}
