package br.com.controlegastos.app

internal object UnavailableAccountDeletionGateway : AccountDeletionGateway {
    override suspend fun loginMethods(): LoginMethods = error("Exclusão de conta indisponível")
    override suspend fun deleteAccountWithPassword(password: String) = error("Exclusão de conta indisponível")
    override suspend fun deleteAccountWithReauth(reauthToken: String) = error("Exclusão de conta indisponível")
    override suspend fun oauthReauthAuthorizationUrl(provider: OAuthProvider): String =
        error("Exclusão de conta indisponível")
    override suspend fun redeemOAuthReauth(code: String): String = error("Exclusão de conta indisponível")
}
