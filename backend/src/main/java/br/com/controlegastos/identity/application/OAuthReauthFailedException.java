package br.com.controlegastos.identity.application;

import br.com.controlegastos.identity.domain.OAuthClientKind;

/** Falha de reautenticação OAuth; o cliente decide o redirect de retorno. */
public class OAuthReauthFailedException extends OAuthLoginFailedException {

    private final OAuthClientKind client;

    public OAuthReauthFailedException(OAuthClientKind client) {
        this.client = client == null ? OAuthClientKind.WEB : client;
    }

    public OAuthClientKind client() {
        return client;
    }
}
