package br.com.controlegastos.investments.application;

public interface TreasuryPriceProvider {

    TreasuryPriceResult fetchLatest();
}
