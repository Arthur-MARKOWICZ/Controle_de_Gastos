package br.com.controlegastos.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Ditado oferecido pela plataforma: abre o reconhecedor e entrega a frase, que não é guardada nem
 * registrada em log. Cancelamento ou indisponibilidade não chamam o retorno.
 */
fun interface VoiceInput {
    fun listen(onText: (String) -> Unit)
}

internal val LocalVoiceInput = staticCompositionLocalOf<VoiceInput?> { null }

/** A folha de lançamento ligada ao ditado; o resultado só a preenche. */
@Composable
internal fun VoiceEntrySheet(
    envelopes: List<EnvelopeView>,
    initialEnvelopeId: String?,
    kind: LedgerKind,
    month: YearMonth,
    today: String,
    onSubmit: (envelopeId: String, entry: NewLedgerEntry, result: FormResult) -> Unit,
    onDismiss: () -> Unit,
    initialAmountDigits: String = "",
    /** Verbas que a voz pode casar, quando a folha mostra só a do card. */
    voiceEnvelopes: List<EnvelopeView> = envelopes,
    startListening: Boolean = false,
) {
    val voice = LocalVoiceInput.current.takeIf { kind == LedgerKind.EXPENSE }
    var spoken by remember { mutableStateOf<SpokenExpense?>(null) }
    val listen: (() -> Unit)? = voice?.let { input ->
        { input.listen { spoken = parseSpokenExpense(it, voiceEnvelopes, today) } }
    }
    LaunchedEffect(Unit) { if (startListening) listen?.invoke() }

    // A folha guarda os campos com `remember`: uma frase nova a recria preenchida.
    key(spoken) {
        val filled = spoken
        EntrySheet(
            envelopes = if (filled == null) envelopes else voiceEnvelopes,
            initialEnvelopeId = filled?.envelopeId ?: initialEnvelopeId,
            kind = kind,
            month = month,
            today = today,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
            initialAmountDigits = if (filled == null) initialAmountDigits else filled.amount?.toAmountDigits().orEmpty(),
            initialOccurredAt = filled?.occurredAt,
            initialDescription = filled?.description.orEmpty(),
            onVoiceRequest = listen,
        )
    }
}
