package br.com.controlegastos.investments.domain;

/** Tipo do lote da B3, informado pelo titular: o ticker não distingue FII de unit ou ETF. */
public enum AssetType {
    STOCK, FII, FIAGRO
}
