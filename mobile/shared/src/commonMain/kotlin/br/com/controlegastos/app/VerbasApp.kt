package br.com.controlegastos.app

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val GENERIC_MFA_ERROR = "Não foi possível concluir a autenticação. Tente novamente."

/**
 * Raiz do aplicativo.
 *
 * Mês e data de referência entram pela plataforma, como os demais recursos que
 * dependem do dispositivo. Os padrões existem para o iOS, que hoje roda sem
 * rede ([VerbasGateways.Unavailable]) e nunca chega a usá-los.
 */
@Composable
fun VerbasApp(
    gateways: VerbasGateways = VerbasGateways.Unavailable,
    currentMonth: YearMonth = YearMonth(1970, 1),
    today: String = currentMonth.firstDay(),
    themePreferenceStore: ThemePreferenceStore = VolatileThemePreferenceStore,
    onThemeResolved: (Boolean) -> Unit = {},
    qrImageContent: @Composable (dataUri: String) -> Unit = { uri -> Text(uri) },
    onShareText: (String) -> Unit = {},
    onOpenReport: (DownloadedReport) -> Unit = {},
    /** Seletor de arquivos do sistema, para a planilha da carteira. */
    onPickSpreadsheet: ((StockImportFile) -> Unit) -> Unit = {},
    /** Abre a URL no navegador do sistema. Vazio desabilita o login social. */
    onOpenInBrowser: ((String) -> Unit)? = null,
    /** Resultado do App Link do login social, entregue pelo sistema. */
    oauthCallback: OAuthCallback? = null,
    onOAuthCallbackHandled: () -> Unit = {},
    /** Lembrete diário local (ADR-0033); o iOS ainda não agenda. */
    reminderScheduler: ReminderScheduler = NoReminderScheduler,
    /** A pessoa tocou no lembrete / widget / tile: abre o lançamento rápido. */
    quickExpenseIntent: Boolean = false,
    /** Verba forçada pelo widget; nulo no atalho genérico. */
    quickExpenseEnvelopeId: String? = null,
    onQuickExpenseIntentHandled: () -> Unit = {},
    /** Ditado do sistema; nulo onde não há (iOS). */
    voiceInput: VoiceInput? = null,
    /** O atalho "Gasto por voz" pede o ditado junto com o lançamento rápido. */
    quickExpenseVoice: Boolean = false,
) {
    val authController = remember(gateways) { AuthSessionController(gateways.auth) }
    val themeController = remember(themePreferenceStore) { ThemePreferenceController(themePreferenceStore) }
    var authState by remember { mutableStateOf<AuthState>(AuthState.Loading) }
    var pendingReauthToken by remember { mutableStateOf<String?>(null) }
    var pendingReauthError by remember { mutableStateOf<String?>(null) }
    var themeMode by remember { mutableStateOf(themeController.mode) }
    val darkTheme = rememberResolvedTheme(themeMode)
    val scope = rememberCoroutineScope()

    LaunchedEffect(authController) { authState = authController.restore() }
    SideEffect { onThemeResolved(darkTheme) }

    // O sistema entregou o App Link do login social: troca o código pela sessão
    // ou entra no segundo fator, e consome o evento para não repetir.
    LaunchedEffect(oauthCallback) {
        when (val callback = oauthCallback) {
            null -> Unit
            is OAuthCallback.Code -> {
                authState = runCatching { authController.completeOAuthHandoff(callback.code) }
                    .getOrElse { AuthState.Anonymous }
                onOAuthCallbackHandled()
            }
            is OAuthCallback.MfaRequired -> {
                authState = authController.requireMfa(callback.challengeId)
                onOAuthCallbackHandled()
            }
            is OAuthCallback.ReauthCode -> {
                val redeemed = runCatching { gateways.accountDeletion.redeemOAuthReauth(callback.code) }
                pendingReauthToken = redeemed.getOrNull()
                pendingReauthError = redeemed.exceptionOrNull()?.let {
                    "Não foi possível concluir a reautenticação. Tente de novo."
                }
                onOAuthCallbackHandled()
            }
            OAuthCallback.Failed -> {
                if (authState is AuthState.Authenticated) {
                    pendingReauthError = "Não foi possível concluir a reautenticação. Tente de novo."
                } else {
                    authState = AuthState.Anonymous
                }
                onOAuthCallbackHandled()
            }
        }
    }

    fun selectTheme(next: ThemeMode) {
        themeController.select(next)
        themeMode = next
    }

    VerbasTheme(darkTheme) {
        CompositionLocalProvider(LocalVoiceInput provides voiceInput) {
        when (val current = authState) {
            AuthState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = "Restaurando sua sessão" })
            }
            AuthState.Anonymous, AuthState.Expired -> AnonymousSurface {
                AuthScreen(
                expired = current == AuthState.Expired,
                themeMode = themeMode,
                onThemeSelected = ::selectTheme,
                onLogin = { email, password, onResult ->
                    scope.launch {
                        runCatching { authController.login(email, password) }
                            .onSuccess { authState = it; onResult(null) }
                            .onFailure { onResult(describeFailure(it, "Não foi possível entrar com os dados informados.")) }
                    }
                },
                onRegister = { email, password, onResult ->
                    scope.launch {
                        runCatching { authController.register(email, password) }
                            .onSuccess { onResult(null) }
                            .onFailure { onResult(describeFailure(it, "Revise os dados e tente novamente.")) }
                    }
                },
                onRecoverPassword = { email, onResult ->
                    scope.launch {
                        runCatching { gateways.auth.requestPasswordReset(email) }
                            .onSuccess { onResult(null) }
                            .onFailure { onResult(describeFailure(it, "Não foi possível enviar o e-mail agora.")) }
                    }
                },
                socialProviders = if (onOpenInBrowser == null) emptyList() else OAuthProvider.entries,
                onSocialLogin = { provider ->
                    onOpenInBrowser?.invoke(gateways.auth.oauthStartUrl(provider))
                },
                )
            }
            is AuthState.MfaRequired -> AnonymousSurface {
                MfaLoginScreen(
                onVerify = { code, onResult ->
                    scope.launch {
                        runCatching { authController.verifyMfa(code) }
                            .onSuccess { authState = it; onResult(null) }
                            .onFailure { onResult(GENERIC_MFA_ERROR) }
                    }
                },
                onUseRecoveryCode = { code, onResult ->
                    scope.launch {
                        runCatching { authController.verifyRecoveryCode(code) }
                            .onSuccess { authState = it; onResult(null) }
                            .onFailure { onResult(GENERIC_MFA_ERROR) }
                    }
                },
                // O desafio expira sozinho; voltar não deixa a sessão autenticada.
                onCancel = { authState = AuthState.Anonymous },
                )
            }
            is AuthState.MfaRecoverySetup -> AnonymousSurface {
                MfaSettingsScreen(
                onStartEnrollment = { password, onResult ->
                    scope.launch {
                        runCatching { gateways.auth.startMfaEnrollment(password, current.restrictedToken) }
                            .onSuccess { onResult(it, null) }
                            .onFailure { onResult(null, "Não foi possível iniciar a configuração. Confira a senha e tente novamente.") }
                    }
                },
                onConfirmEnrollment = { code, onResult ->
                    scope.launch {
                        runCatching { gateways.auth.confirmMfaEnrollment(code, current.restrictedToken) }
                            .onSuccess { onResult(it, null) }
                            .onFailure { onResult(null, "Código inválido ou expirado. Gere um novo QR Code e tente novamente.") }
                    }
                },
                onComplete = { authState = authController.finishMfaRecoverySetup() },
                qrImageContent = qrImageContent,
                onShareText = onShareText,
                )
            }
            is AuthState.Authenticated -> SignedInApp(
                user = current.user,
                gateways = gateways,
                currentMonth = currentMonth,
                today = today,
                themeMode = themeMode,
                onThemeSelected = ::selectTheme,
                qrImageContent = qrImageContent,
                onShareText = onShareText,
                onOpenReport = onOpenReport,
                onPickSpreadsheet = onPickSpreadsheet,
                onOpenInBrowser = onOpenInBrowser,
                reminderScheduler = reminderScheduler,
                quickExpenseIntent = quickExpenseIntent,
                quickExpenseEnvelopeId = quickExpenseEnvelopeId,
                onQuickExpenseIntentHandled = onQuickExpenseIntentHandled,
                pendingReauthToken = pendingReauthToken,
                pendingReauthError = pendingReauthError,
                onReauthConsumed = {
                    pendingReauthToken = null
                    pendingReauthError = null
                },
                onSignOut = {
                    pendingReauthToken = null
                    pendingReauthError = null
                    authState = AuthState.Anonymous
                    scope.launch { runCatching { authController.logout() } }
                },
                // O refresh falhou: volta ao login explicando o motivo, em vez de
                // deixar as telas repetirem "sessão expirada" sem saída.
                onSessionExpired = { authState = AuthState.Expired },
                quickExpenseVoice = quickExpenseVoice,
            )
        }
        }
    }
}

/**
 * Telas sem sessão.
 *
 * Elas não passam pelo `Scaffold` autenticado, então a área segura é aplicada
 * aqui: no Android edge-to-edge o título e os campos ficariam sob a status bar.
 */
@Composable
private fun AnonymousSurface(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { content() }
}

/**
 * Aplicativo autenticado: barra inferior para os destinos recorrentes e uma
 * pilha para os destinos alcançados a partir deles.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SignedInApp(
    user: AuthUser,
    gateways: VerbasGateways,
    currentMonth: YearMonth,
    today: String,
    themeMode: ThemeMode,
    onThemeSelected: (ThemeMode) -> Unit,
    qrImageContent: @Composable (String) -> Unit,
    onShareText: (String) -> Unit,
    onOpenReport: (DownloadedReport) -> Unit,
    onPickSpreadsheet: ((StockImportFile) -> Unit) -> Unit,
    onOpenInBrowser: ((String) -> Unit)?,
    reminderScheduler: ReminderScheduler,
    quickExpenseIntent: Boolean,
    quickExpenseEnvelopeId: String?,
    onQuickExpenseIntentHandled: () -> Unit,
    onSignOut: () -> Unit,
    onSessionExpired: () -> Unit,
    quickExpenseVoice: Boolean,
    pendingReauthToken: String? = null,
    pendingReauthError: String? = null,
    onReauthConsumed: () -> Unit = {},
) {
    var backStack by remember { mutableStateOf<BackStack>(listOf(Route.Overview)) }
    var quickExpenseRequested by remember { mutableStateOf(false) }
    var forcedEnvelopeId by remember { mutableStateOf<String?>(null) }
    var voiceRequested by remember { mutableStateOf(false) }
    var confirmingBudgetSplit by remember { mutableStateOf(false) }
    val reminder = remember(gateways, reminderScheduler) {
        ReminderSettingsController(gateways.notifications, reminderScheduler)
    }
    // Ao abrir o app, o agendamento local segue o horário salvo na API.
    LaunchedEffect(reminder) { reminder.sync() }
    LaunchedEffect(quickExpenseIntent, quickExpenseEnvelopeId) {
        if (quickExpenseIntent) {
            backStack = listOf(Route.Overview)
            forcedEnvelopeId = quickExpenseEnvelopeId
            voiceRequested = quickExpenseVoice
            quickExpenseRequested = true
            onQuickExpenseIntentHandled()
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Escopo do app, não da tela: a gravação pendente sobrevive à saída da home.
    val homeNote = remember(gateways, scope) { HomeNoteController(gateways.userNote, scope) }
    var panelSyncToken by remember { mutableStateOf(0) }
    // Recarregado a cada navegação: ativar ou desativar em "Negócio" reflete nas outras telas.
    var business by remember(gateways) { mutableStateOf<BusinessProfileView?>(null) }
    LaunchedEffect(gateways, backStack.current) {
        business = runCatching { gateways.business.loadBusinessProfile() }.getOrNull()
    }

    val monthClosingController = remember(gateways) {
        MonthClosingController(gateways.monthClosing, gateways.envelopes)
    }
    // Primeira abertura autenticada no mês novo: se pending, o ritual cobre o shell.
    LaunchedEffect(monthClosingController) { monthClosingController.checkPending() }

    val financeController = remember(gateways, currentMonth) {
        FinanceDashboardController(
            gateways.ledger,
            currentMonth,
            gateways.envelopes,
            gateways.income,
            gateways.alerts,
            gateways.reports,
        )
    }
    val historyController = remember(gateways, currentMonth) { HistoryController(gateways.ledger, currentMonth) }
    val timelineController = remember(gateways) { TimelineController(gateways.ledger) }

    // O mês vive dentro de cada controlador, que não é observável: a casca
    // guarda o mês de cada tela para decidir se ainda oferece "Novo gasto".
    var panelMonth by remember(financeController) { mutableStateOf(financeController.month) }
    var historyMonth by remember(historyController) { mutableStateOf(historyController.month) }

    fun go(next: Route) {
        backStack = backStack.push(next)
    }

    fun goBack() {
        backStack = backStack.pop()
    }

    fun notify(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    /** A renda ou as verbas podem ter mudado no fluxo: o painel recarrega. */
    fun leaveBudgetSplit() {
        goBack()
        scope.launch {
            financeController.refresh()
            panelSyncToken++
        }
    }

    /** Voltar pedido pela pessoa (seta do topo ou sistema). */
    fun back() {
        when {
            backStack.current != Route.BudgetSplit -> goBack()
            // Durante a confirmação o voltar é consumido e nada acontece.
            !confirmingBudgetSplit -> leaveBudgetSplit()
        }
    }

    fun notifyEntryRegistered(registered: RegisterEntryResult) {
        scope.launch {
            val result = snackbar.showSnackbar(
                message = registered.message,
                actionLabel = if (registered.undoable) "Desfazer" else null,
            )
            if (result == SnackbarResult.ActionPerformed) {
                runCatching { financeController.deleteEntry(registered.entryId) }
                    .onSuccess {
                        panelSyncToken++
                        if (backStack.current == Route.History) {
                            historyController.refresh()
                        }
                    }
                    .onFailure {
                        snackbar.showSnackbar(
                            describeFailure(it, "Não foi possível desfazer o lançamento."),
                        )
                    }
            }
        }
    }

    BackHandler(enabled = backStack.canGoBack && !monthClosingController.visible) { back() }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            floatingActionButton = {
                // Mês futuro não tem data de lançamento válida: sem atalho nele.
                val monthInView = if (backStack.current == Route.History) historyMonth else panelMonth
                if (backStack.current in QUICK_EXPENSE_ROUTES && canRegisterIn(monthInView, today)) {
                    ExtendedFloatingActionButton(onClick = { quickExpenseRequested = true }) { Text("Registrar gasto") }
                }
            },
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        if (backStack.canGoBack) {
                            IconButton(
                                onClick = ::back,
                                enabled = backStack.current != Route.BudgetSplit || !confirmingBudgetSplit,
                                modifier = Modifier.height(TouchTarget),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Voltar",
                                )
                            }
                        }
                    },
                    // O e-mail não é o assunto de nenhuma tela: ele fica em Mais,
                    // e a barra superior diz só onde a pessoa está.
                    title = { Text(backStack.current.title, fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    TOP_LEVEL_ROUTES.forEach { destination ->
                        NavigationBarItem(
                            selected = backStack.topLevel == destination,
                            onClick = { backStack = backStack.selectTopLevel(destination) },
                            icon = {
                                Icon(
                                    imageVector = iconOf(destination),
                                    contentDescription = null,
                                )
                            },
                            label = { Text(destination.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (val current = backStack.current) {
                    Route.Overview, Route.Envelopes, Route.Goals, Route.AnnualExpenses -> MonthWorkspaceScreen(
                        route = current,
                        controller = financeController,
                        sharing = gateways.sharing,
                        sharedEnvelope = gateways.sharedEnvelope,
                        currentUserId = user.id,
                        recurring = gateways.recurring,
                        extraIncome = gateways.extraIncome,
                        homeNote = homeNote,
                        today = today,
                        onOpenEntries = { go(Route.EnvelopeEntries(it.id, it.name)) },
                        onOpenHistory = { backStack = backStack.selectTopLevel(Route.History) },
                        onOpenSimulation = { go(Route.Simulation) },
                        onNotify = ::notify,
                        onEntryRegistered = ::notifyEntryRegistered,
                        onSessionExpired = onSessionExpired,
                        onMonthChanged = { panelMonth = it },
                        quickExpenseRequested = quickExpenseRequested,
                        quickExpenseEnvelopeId = forcedEnvelopeId,
                        quickExpenseVoice = voiceRequested,
                        onQuickExpenseHandled = {
                            quickExpenseRequested = false
                            forcedEnvelopeId = null
                            voiceRequested = false
                        },
                        panelSyncToken = panelSyncToken,
                        business = business,
                        onOpenBudgetSplit = { go(Route.BudgetSplit) },
                    )
                    Route.BudgetSplit -> BudgetSplitScreen(
                        gateway = gateways.budgetSplit,
                        onClose = ::leaveBudgetSplit,
                        onConfirmed = {
                            leaveBudgetSplit()
                            notify("Verbas criadas.")
                        },
                        income = gateways.income,
                        onSessionExpired = onSessionExpired,
                        onConfirmingChange = { confirmingBudgetSplit = it },
                    )
                    Route.Simulation -> SimulationScreen(
                        // A API não simula verbas fora do orçamento pessoal.
                        envelopes = financeController.dashboard?.envelopes.orEmpty().inPersonalBudget(),
                        gateway = gateways.projection,
                        onSessionExpired = onSessionExpired,
                    )
                    Route.History -> HistoryScreen(
                        controller = historyController,
                        envelopeGateway = gateways.envelopes,
                        today = today,
                        timeline = timelineController,
                        onSessionExpired = onSessionExpired,
                        onMonthChanged = { historyMonth = it },
                        onNotify = ::notify,
                        onEntryRegistered = ::notifyEntryRegistered,
                        quickExpenseRequested = quickExpenseRequested,
                        onQuickExpenseHandled = {
                            quickExpenseRequested = false
                            forcedEnvelopeId = null
                        },
                        // O lançamento feito na aba Gastos recarrega também o painel,
                        // que é quem guarda saldo e alertas do mês.
                        onRegisterEntry = { envelopeId, name, entry ->
                            financeController.registerEntry(envelopeId, entry, name)
                        },
                    )
                    Route.More -> MoreScreen(
                        email = user.email,
                        themeMode = themeMode,
                        onThemeSelected = onThemeSelected,
                        onOpen = ::go,
                        reminder = reminder,
                        mei = business?.type == BusinessType.MEI,
                        onLogout = {
                            reminder.signOut()
                            onSignOut()
                        },
                        dataExport = gateways.dataExport,
                        today = today,
                        onOpenFile = onOpenReport,
                        accountDeletion = gateways.accountDeletion,
                        pendingReauthToken = pendingReauthToken,
                        pendingReauthError = pendingReauthError,
                        onOpenInBrowser = onOpenInBrowser,
                        onReauthConsumed = onReauthConsumed,
                        onAccountDeleted = onSignOut,
                    )
                    Route.Subscriptions -> SubscriptionsScreen(gateways.subscriptions, currentMonth)
                    Route.Business -> BusinessScreen(gateways.business, today)
                    Route.Reports -> ReportsScreen(
                        gateway = gateways.reports,
                        currentMonth = currentMonth,
                        onOpenReport = onOpenReport,
                        onNotify = ::notify,
                    )
                    Route.IncomeHistory -> IncomeHistoryScreen(gateways.income)
                    Route.Carteira -> CarteiraScreen(
                        gateway = gateways.investments,
                        onNotify = ::notify,
                        onOpenReport = onOpenReport,
                        onPickSpreadsheet = onPickSpreadsheet,
                    )
                    Route.Security -> SecurityScreen(
                        gateway = gateways.auth,
                        qrImageContent = qrImageContent,
                        onShareText = onShareText,
                        onOpenInBrowser = onOpenInBrowser,
                        onLoggedOut = onSignOut,
                        onNotify = ::notify,
                    )
                    is Route.EnvelopeEntries -> EnvelopeEntriesScreen(
                        envelopeId = current.envelopeId,
                        envelopeName = current.envelopeName,
                        gateway = gateways.ledger,
                        month = financeController.month,
                        isCurrentMonth = financeController.isCurrentMonth,
                    )
                }
            }
        }
        if (monthClosingController.visible) {
            MonthClosingHost(monthClosingController)
        }
    }
}

/** Telas de mês em que o gasto é o lançamento comum; em Metas o card já oferece o aporte. */
private val QUICK_EXPENSE_ROUTES =
    setOf<Route>(Route.Overview, Route.Envelopes, Route.AnnualExpenses, Route.History)

private fun iconOf(route: Route.TopLevel): ImageVector = when (route) {
    Route.Overview -> Icons.Outlined.Home
    Route.Envelopes -> Icons.Outlined.AccountBalanceWallet
    Route.History -> Icons.AutoMirrored.Outlined.List
    Route.More -> Icons.Outlined.MoreHoriz
}
