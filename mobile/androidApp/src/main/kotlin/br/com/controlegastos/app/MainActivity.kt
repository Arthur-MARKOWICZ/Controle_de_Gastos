package br.com.controlegastos.app

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth as JavaYearMonth
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val REFERENCE_ZONE: ZoneId = ZoneId.of("America/Sao_Paulo")

/** Sobrevive à activity: a atualização dos widgets começa justamente quando ela para. */
private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    /** Atalho "Gasto por voz". */
    private var quickExpenseVoice by mutableStateOf(false)

    private var onSpokenText: ((String) -> Unit)? = null

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            ?.let { onSpokenText?.invoke(it) }
        onSpokenText = null
    }

    /** Aviso na primeira vez (ADR-0050); a frase não é guardada nem registrada. */
    private fun listen(onText: (String) -> Unit) {
        val preferences = getSharedPreferences("voz", MODE_PRIVATE)
        fun start() {
            onSpokenText = onText
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Diga, por exemplo: gastei 32 no mercado")
            try {
                speech.launch(intent)
            } catch (unavailable: ActivityNotFoundException) {
                Toast.makeText(this, "Voz indisponível neste aparelho. Digite o gasto.", Toast.LENGTH_LONG).show()
            }
        }
        if (preferences.getBoolean("aviso_visto", false)) return start()
        AlertDialog.Builder(this)
            .setTitle("Gasto por voz")
            .setMessage(
                "Quem reconhece a fala é o sistema do aparelho, que pode enviar o áudio ao fornecedor. " +
                    "O Verbas não grava áudio nem guarda o que você disser.",
            )
            .setPositiveButton("Continuar") { _, _ ->
                preferences.edit().putBoolean("aviso_visto", true).apply()
                start()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Ao sair do app os widgets passam a ser o que se vê: é quando precisam estar em dia. */
    override fun onStop() {
        super.onStop()
        val context = applicationContext
        widgetScope.launch { VerbasWidgets.refresh(context) }
    }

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
        val appContext = applicationContext
        val gateway = AndroidApiGateway(client, appContext.cacheDir) { VerbasWidgets.refresh(appContext) }
        publishShortcuts()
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
                    budgetSplit = gateway,
                    sharedEnvelope = gateway,
                    projection = gateway,
                    subscriptions = gateway,
                    business = gateway,
                    dataExport = gateway,
                    accountDeletion = gateway,
                ),
                voiceInput = VoiceInput(::listen),
                quickExpenseVoice = quickExpenseVoice,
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
                    quickExpenseVoice = false
                },
            )
        }
    }

    private fun applyQuickExpenseExtras(intent: Intent) {
        if (!intent.getBooleanExtra(EXTRA_QUICK_EXPENSE, false)) return
        quickExpenseIntent = true
        quickExpenseEnvelopeId = intent.getStringExtra(EXTRA_ENVELOPE_ID)?.takeIf { it.isNotBlank() }
        quickExpenseVoice = intent.getBooleanExtra(EXTRA_VOICE, false)
        // O ditado é pedido uma vez: recriar a activity não o reabre.
        intent.removeExtra(EXTRA_VOICE)
    }

    private fun publishShortcuts() {
        ShortcutManagerCompat.setDynamicShortcuts(
            this,
            QuickExpenseShortcuts.specs.map { spec ->
                ShortcutInfoCompat.Builder(this, spec.id)
                    .setShortLabel(spec.label)
                    .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(QuickExpenseIntents.intentFor(this, spec.link))
                    .build()
            },
        )
    }

    companion object {
        // Alguns provedores entregam xlsx como octet-stream.
        private val SPREADSHEET_TYPES = arrayOf(mimeTypeOf("modelo.xlsx"), "application/octet-stream")

        const val EXTRA_QUICK_EXPENSE = "br.com.controlegastos.QUICK_EXPENSE"
        const val EXTRA_ENVELOPE_ID = "br.com.controlegastos.ENVELOPE_ID"
        const val EXTRA_VOICE = "br.com.controlegastos.VOICE"
    }
}
