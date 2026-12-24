package br.com.controlegastos.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val CONFIRMATION = "EXCLUIR"
internal const val ACCOUNT_DELETION_WARNING =
    "Esta ação é irreversível. Os seus dados pessoais e financeiros serão excluídos. " +
        "Acertos em verbas compartilhadas de outras pessoas permanecem no histórico, " +
        "ligados só à conta anonimizada."

interface AccountDeletionGateway {
    suspend fun loginMethods(): LoginMethods
    suspend fun deleteAccountWithPassword(password: String)
    suspend fun deleteAccountWithReauth(reauthToken: String)
    suspend fun oauthReauthAuthorizationUrl(provider: OAuthProvider): String
    suspend fun redeemOAuthReauth(code: String): String
}

@Composable
internal fun AccountDeletionCard(
    gateway: AccountDeletionGateway,
    pendingReauthToken: String?,
    pendingReauthError: String? = null,
    onOpenInBrowser: ((String) -> Unit)?,
    onReauthConsumed: () -> Unit = {},
    onDeleted: () -> Unit,
) {
    var methods by remember { mutableStateOf<LoginMethods?>(null) }
    var open by remember { mutableStateOf(pendingReauthToken != null) }
    var confirmation by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var reauthToken by remember { mutableStateOf(pendingReauthToken) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(gateway) {
        methods = runCatching { gateway.loginMethods() }.getOrElse {
            error = "Não foi possível carregar os métodos de login."
            null
        }
    }
    LaunchedEffect(pendingReauthToken) {
        if (pendingReauthToken != null) {
            reauthToken = pendingReauthToken
            open = true
            onReauthConsumed()
        }
    }
    LaunchedEffect(pendingReauthError) {
        if (pendingReauthError != null) {
            error = pendingReauthError
            reauthToken = null
            open = true
        }
    }

    val confirmed = confirmation == CONFIRMATION
    val socialOnly = methods?.hasPassword == false
    val canSubmit = methods != null && confirmed && !busy &&
        (methods?.hasPassword != true || password.isNotBlank()) &&
        (!socialOnly || reauthToken != null)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Excluir conta", style = MaterialTheme.typography.titleMedium)
        Text(ACCOUNT_DELETION_WARNING, style = MaterialTheme.typography.bodySmall)
        if (!open) {
            OutlinedButton(
                onClick = { open = true },
                modifier = Modifier.fillMaxWidth().height(TouchTarget),
            ) { Text("Excluir minha conta") }
        } else {
            OutlinedTextField(
                value = confirmation,
                onValueChange = { confirmation = it },
                label = { Text("Digite EXCLUIR para confirmar") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (methods?.hasPassword == true) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Senha atual") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (socialOnly) {
                if (reauthToken != null) {
                    Text("Reautenticação concluída. Confirme a exclusão.")
                } else {
                    methods?.linkedProviders.orEmpty().forEach { provider ->
                        OutlinedButton(
                            enabled = onOpenInBrowser != null && !busy,
                            onClick = {
                                scope.launch {
                                    runCatching { gateway.oauthReauthAuthorizationUrl(provider) }
                                        .onSuccess { onOpenInBrowser?.invoke(it) }
                                        .onFailure { error = "Não foi possível iniciar a reautenticação." }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(TouchTarget),
                        ) { Text("Reautenticar com ${provider.label}") }
                    }
                }
            }
            Button(
                enabled = canSubmit,
                onClick = {
                    val currentMethods = methods ?: return@Button
                    val token = reauthToken
                    busy = true
                    error = null
                    scope.launch {
                        val result = runCatching {
                            if (currentMethods.hasPassword) {
                                gateway.deleteAccountWithPassword(password)
                            } else if (token != null) {
                                gateway.deleteAccountWithReauth(token)
                            } else {
                                error("Reautentique com o provedor conectado antes de excluir.")
                            }
                        }
                        busy = false
                        result.onSuccess { onDeleted() }
                            .onFailure {
                                if (!currentMethods.hasPassword) reauthToken = null
                                error = "Não foi possível excluir a conta. Tente de novo."
                            }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth().height(TouchTarget),
            ) { Text(if (busy) "Aguarde…" else "Excluir definitivamente") }
            OutlinedButton(
                onClick = {
                    open = false
                    reauthToken = null
                    confirmation = ""
                    password = ""
                    onReauthConsumed()
                },
                modifier = Modifier.fillMaxWidth().height(TouchTarget),
            ) { Text("Cancelar") }
        }
        error?.let { message ->
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
    }
}
