package br.com.controlegastos.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth as JavaYearMonth
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val REFERENCE_ZONE: ZoneId = ZoneId.of("America/Sao_Paulo")

class MainActivity : ComponentActivity() {

    /** App Link do login social; a activity é singleTask e pode recebê-lo já aberta. */
    private var pendingOAuthCallback by mutableStateOf<OAuthCallback?>(null)

    /** Toque no lembrete diário / widget / tile: abre o lançamento rápido. */
    private var quickExpenseIntent by mutableStateOf(false)

    /** Verba forçada pelo widget (UUID); nulo no atalho genérico. */
    private var quickExpenseEnvelopeId by mutableStateOf<String?>(null)

    private var onSpreadsheetPicked: ((StockImportFile) -> Unit)? = null

    // Seletor do sistema: acesso só ao arquivo escolhido, sem permissão de armazenamento.
    private val spreadsheetPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val deliver = onSpreadsheetPicked
        onSpreadsheetPicked = null
        if (uri == null || deliver == null) return@registerForActivityResult
        lifecycleScope.launch {
            // Fora da thread principal: o provedor pode buscar o arquivo na rede.
            val bytes = withContext(Dispatchers.IO) { readSpreadsheet(uri) }
            deliver(StockImportFile("carteira.xlsx", bytes))
        }
    }

    /** Lê no máximo um byte além do limite, para a API recusar. Falha vira arquivo vazio, também recusado. */
    private fun readSpreadsheet(uri: Uri): ByteArray = runCatching {
        contentResolver.openInputStream(uri)!!.use { input ->
            val content = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (content.size() <= StockImportFile.MAX_BYTES) {
                val read = input.read(buffer)
                if (read < 0) break
                content.write(buffer, 0, minOf(read, StockImportFile.MAX_BYTES + 1 - content.size()))
            }
            content.toByteArray()
        }
    }.getOrDefault(ByteArray(0))

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        oauthCallbackOf(intent)?.let { pendingOAuthCallback = it }
        applyQuickExpenseExtras(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingOAuthCallback = oauthCallbackOf(intent)
        applyQuickExpenseExtras(intent)
        val client = SharedApiClient.get(applicationContext)
        val reminderScheduler = AndroidReminderScheduler(this)
        val gateway = AndroidApiGateway(client, applicationContext.cacheDir)
        val themeStore = AndroidThemePreferenceStore(applicationContext)
        setContent {
            VerbasApp(
                gateways = VerbasGateways(
                    auth = gateway,
                    envelopes = gateway,
                    ledger = gateway,
                    income = gateway,
                    reports = gateway,
                    alerts = gateway,
                    sharing = gateway,
                    recurring = gateway,
                    notifications = gateway,
                    investments = gateway,
                    monthClosing = gateway,
                    extraIncome = gateway,
                    userNote = gateway,
                    sharedEnvelope = gateway,
                    projection = gateway,
                    subscriptions = gateway,
                ),
                // Data e mês de referência vêm da plataforma, no mesmo fuso que o
                // backend usa para resolver o mês corrente.
                currentMonth = JavaYearMonth.now(REFERENCE_ZONE)
                    .let { YearMonth(it.year, it.monthValue) },
                today = LocalDate.now(REFERENCE_ZONE).toString(),
                themePreferenceStore = themeStore,
                onThemeResolved = { dark ->
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                        navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    )
                },
                qrImageContent = { dataUri -> AndroidQrImage(dataUri) },
                onShareText = { text -> sharePlainText(text) },
                onOpenReport = { report -> openReport(report) },
                onPickSpreadsheet = { picked ->
                    onSpreadsheetPicked = picked
                    spreadsheetPicker.launch(SPREADSHEET_TYPES)
                },
                onOpenInBrowser = { url -> openOAuthInBrowser(url) },
                oauthCallback = pendingOAuthCallback,
                onOAuthCallbackHandled = { pendingOAuthCallback = null },
                reminderScheduler = reminderScheduler,
                quickExpenseIntent = quickExpenseIntent,
                quickExpenseEnvelopeId = quickExpenseEnvelopeId,
                onQuickExpenseIntentHandled = {
                    quickExpenseIntent = false
                    quickExpenseEnvelopeId = null
                },
            )
        }
    }

    private fun applyQuickExpenseExtras(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_QUICK_EXPENSE, false)) return
        quickExpenseIntent = true
        quickExpenseEnvelopeId = intent.getStringExtra(EXTRA_ENVELOPE_ID)?.takeIf { it.isNotBlank() }
    }

    companion object {
        // Alguns provedores entregam xlsx como octet-stream.
        private val SPREADSHEET_TYPES = arrayOf(mimeTypeOf("modelo.xlsx"), "application/octet-stream")

        const val EXTRA_QUICK_EXPENSE = "br.com.controlegastos.QUICK_EXPENSE"
        const val EXTRA_ENVELOPE_ID = "br.com.controlegastos.ENVELOPE_ID"
    }
}
