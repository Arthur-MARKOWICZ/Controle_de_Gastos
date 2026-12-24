package br.com.controlegastos.identity.domain;

/** Finalidade do state OAuth: login, vínculo ou reautenticação (ADR-0052). */
public enum OAuthPurpose {
    LOGIN,
    LINK,
    REAUTH
}
