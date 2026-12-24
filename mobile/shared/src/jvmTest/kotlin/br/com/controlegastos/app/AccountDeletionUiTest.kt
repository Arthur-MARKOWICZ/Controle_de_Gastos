package br.com.controlegastos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AccountDeletionUiTest {

    private class FakeDeletion(
        private val methods: LoginMethods,
    ) : AccountDeletionGateway {
        val passwords = mutableListOf<String>()
        val tokens = mutableListOf<String>()
        override suspend fun loginMethods(): LoginMethods = methods
        override suspend fun deleteAccountWithPassword(password: String) {
            passwords += password
        }
        override suspend fun deleteAccountWithReauth(reauthToken: String) {
            tokens += reauthToken
        }
        override suspend fun oauthReauthAuthorizationUrl(provider: OAuthProvider) = "https://api.example/reauth"
        override suspend fun redeemOAuthReauth(code: String) = "token-$code"
    }

    @Test
    fun `mostra aviso e so exclui depois de EXCLUIR e senha`() = runComposeUiTest {
        val gateway = FakeDeletion(LoginMethods(hasPassword = true, linkedProviders = emptyList()))
        var deleted = false
        setContent {
            VerbasTheme(darkTheme = false) {
                AccountDeletionCard(gateway, null, onOpenInBrowser = null) { deleted = true }
            }
        }

        onNodeWithText("Excluir minha conta").performClick()
        onNodeWithText("irreversível", substring = true).assertExists()
        onNodeWithText("verbas compartilhadas", substring = true).assertExists()
        onNodeWithText("Excluir definitivamente").performClick()
        waitForIdle()
        assertTrue(gateway.passwords.isEmpty())

        onNodeWithText("Digite EXCLUIR para confirmar").performTextInput("EXCLUIR")
        onNodeWithText("Senha atual").performTextInput("frase segura de teste")
        onNodeWithText("Excluir definitivamente").performClick()
        waitForIdle()

        assertEquals(listOf("frase segura de teste"), gateway.passwords)
        assertTrue(deleted)
    }

    @Test
    fun `conta social exclui com reauthToken pendente`() = runComposeUiTest {
        val gateway = FakeDeletion(LoginMethods(hasPassword = false, linkedProviders = listOf(OAuthProvider.GOOGLE)))
        var deleted = false
        setContent {
            VerbasTheme(darkTheme = false) {
                AccountDeletionCard(gateway, "prova-social", onOpenInBrowser = null) { deleted = true }
            }
        }

        onNodeWithText("Digite EXCLUIR para confirmar").performTextInput("EXCLUIR")
        onNodeWithText("Excluir definitivamente").performClick()
        waitForIdle()

        assertEquals(listOf("prova-social"), gateway.tokens)
        assertTrue(deleted)
    }

    @Test
    fun `cancelar nao exclui a conta`() = runComposeUiTest {
        val gateway = FakeDeletion(LoginMethods(hasPassword = true, linkedProviders = emptyList()))
        setContent {
            VerbasTheme(darkTheme = false) { AccountDeletionCard(gateway, null, onOpenInBrowser = null) {} }
        }

        onNodeWithText("Excluir minha conta").performClick()
        onNodeWithText("Cancelar").performClick()
        waitForIdle()

        assertTrue(gateway.passwords.isEmpty())
        onNodeWithText("Excluir minha conta").assertExists()
    }

    @Test
    fun `palavra diferente de EXCLUIR nao envia a exclusao`() = runComposeUiTest {
        val gateway = FakeDeletion(LoginMethods(hasPassword = true, linkedProviders = emptyList()))
        setContent {
            VerbasTheme(darkTheme = false) { AccountDeletionCard(gateway, null, onOpenInBrowser = null) {} }
        }

        onNodeWithText("Excluir minha conta").performClick()
        onNodeWithText("Digite EXCLUIR para confirmar").performTextInput("excluir")
        onNodeWithText("Senha atual").performTextInput("frase segura de teste")
        onNodeWithText("Excluir definitivamente").performClick()
        waitForIdle()

        assertTrue(gateway.passwords.isEmpty())
    }

    @Test
    fun `falha na exclusao mostra erro e nao encerra`() = runComposeUiTest {
        val gateway = object : AccountDeletionGateway {
            override suspend fun loginMethods() = LoginMethods(true, emptyList())
            override suspend fun deleteAccountWithPassword(password: String) = error("401")
            override suspend fun deleteAccountWithReauth(reauthToken: String) = error("401")
            override suspend fun oauthReauthAuthorizationUrl(provider: OAuthProvider) = "https://x"
            override suspend fun redeemOAuthReauth(code: String) = "t"
        }
        var deleted = false
        setContent {
            VerbasTheme(darkTheme = false) { AccountDeletionCard(gateway, null, onOpenInBrowser = null) { deleted = true } }
        }

        onNodeWithText("Excluir minha conta").performClick()
        onNodeWithText("Digite EXCLUIR para confirmar").performTextInput("EXCLUIR")
        onNodeWithText("Senha atual").performTextInput("errada")
        onNodeWithText("Excluir definitivamente").performClick()
        waitForIdle()

        onNodeWithText("Não foi possível excluir a conta.", substring = true).assertExists()
        assertTrue(!deleted)
    }

    @Test
    fun `conta social sem token oferece reautenticacao`() = runComposeUiTest {
        val gateway = FakeDeletion(LoginMethods(hasPassword = false, linkedProviders = listOf(OAuthProvider.GITHUB)))
        val opened = mutableListOf<String>()
        setContent {
            VerbasTheme(darkTheme = false) {
                AccountDeletionCard(gateway, null, onOpenInBrowser = { opened += it }) {}
            }
        }

        onNodeWithText("Excluir minha conta").performClick()
        waitForIdle()
        onNodeWithText("Reautenticar com GitHub").performClick()
        waitForIdle()

        assertEquals(listOf("https://api.example/reauth"), opened)
    }

    @Test
    fun `methods nulos nao disparam exclusao social`() = runComposeUiTest {
        val gateway = object : AccountDeletionGateway {
            override suspend fun loginMethods(): LoginMethods {
                kotlinx.coroutines.awaitCancellation()
            }
            override suspend fun deleteAccountWithPassword(password: String) = error("não deveria excluir")
            override suspend fun deleteAccountWithReauth(reauthToken: String) = error("não deveria excluir")
            override suspend fun oauthReauthAuthorizationUrl(provider: OAuthProvider) = "https://x"
            override suspend fun redeemOAuthReauth(code: String) = "t"
        }
        setContent {
            VerbasTheme(darkTheme = false) {
                AccountDeletionCard(gateway, "prova-social", onOpenInBrowser = null) {}
            }
        }

        onNodeWithText("Digite EXCLUIR para confirmar").performTextInput("EXCLUIR")
        onNodeWithText("Excluir definitivamente").performClick()
        waitForIdle()
        onNodeWithText("Excluir definitivamente").assertExists()
    }

    @Test
    fun `falha na exclusao social limpa o token e volta a pedir reautenticacao`() = runComposeUiTest {
        val gateway = object : AccountDeletionGateway {
            override suspend fun loginMethods() = LoginMethods(false, listOf(OAuthProvider.GOOGLE))
            override suspend fun deleteAccountWithPassword(password: String) = error("n/a")
            override suspend fun deleteAccountWithReauth(reauthToken: String) = error("401")
            override suspend fun oauthReauthAuthorizationUrl(provider: OAuthProvider) = "https://x"
            override suspend fun redeemOAuthReauth(code: String) = "t"
        }
        setContent {
            VerbasTheme(darkTheme = false) {
                AccountDeletionCard(gateway, "prova-expirada", onOpenInBrowser = {}) {}
            }
        }

        onNodeWithText("Digite EXCLUIR para confirmar").performTextInput("EXCLUIR")
        onNodeWithText("Excluir definitivamente").performClick()
        waitForIdle()

        onNodeWithText("Não foi possível excluir a conta.", substring = true).assertExists()
        onNodeWithText("Reautenticar com Google").assertExists()
        onNodeWithText("Reautenticação concluída.", substring = true).assertDoesNotExist()
    }

    @Test
    fun `erro de reautenticacao aparece e permite tentar de novo`() = runComposeUiTest {
        val gateway = FakeDeletion(LoginMethods(hasPassword = false, linkedProviders = listOf(OAuthProvider.GOOGLE)))
        setContent {
            VerbasTheme(darkTheme = false) {
                AccountDeletionCard(
                    gateway,
                    pendingReauthToken = null,
                    pendingReauthError = "Não foi possível concluir a reautenticação. Tente de novo.",
                    onOpenInBrowser = {},
                ) {}
            }
        }

        waitForIdle()
        onNodeWithText("Não foi possível concluir a reautenticação.", substring = true).assertExists()
        onNodeWithText("Reautenticar com Google").assertExists()
    }

    @Test
    fun `aviso de exclusao permanece visivel antes de abrir o formulario`() = runComposeUiTest {
        val gateway = FakeDeletion(LoginMethods(true, emptyList()))
        setContent {
            VerbasTheme(darkTheme = false) { AccountDeletionCard(gateway, null, onOpenInBrowser = null) {} }
        }

        onNodeWithText("irreversível", substring = true).assertExists()
        onNodeWithText("Excluir minha conta").assertExists()
    }
}
