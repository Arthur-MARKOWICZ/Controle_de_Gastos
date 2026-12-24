package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.B3Ticker;

/** Fonte externa de fundamentos (ADR-0054); só a bolsai implementa. */
public interface FundamentalsProvider {

    boolean isConfigured();

    /** Uma requisição para um ticker. Nunca lança exceção por falha do provedor. */
    FundamentalsResult fetch(B3Ticker ticker, AssetType assetType);
}
