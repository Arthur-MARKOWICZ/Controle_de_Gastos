package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.application.FundamentalsProvider;
import br.com.controlegastos.investments.application.QuoteProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** Escolhe o provedor de cotação (ADR-0051): bolsai quando há chave, senão brapi. */
@Configuration(proxyBeanMethods = false)
class QuoteProviderConfiguration {

    @Bean
    QuoteProvider quoteProvider(
            @Value("${app.investments.quotes.bolsai-base-url}") String bolsaiBaseUrl,
            @Value("${app.investments.quotes.bolsai-key:}") String bolsaiKey,
            @Value("${app.investments.quotes.brapi-base-url}") String brapiBaseUrl,
            @Value("${app.investments.quotes.brapi-token:}") String brapiToken) {
        return bolsaiKey.isBlank()
                ? new BrapiQuoteProvider(brapiBaseUrl, brapiToken)
                : new BolsaiQuoteProvider(bolsaiBaseUrl, bolsaiKey);
    }

    /** Sem chave da bolsai fica desligado (ADR-0054). */
    @Bean
    FundamentalsProvider fundamentalsProvider(
            @Value("${app.investments.quotes.bolsai-base-url}") String bolsaiBaseUrl,
            @Value("${app.investments.quotes.bolsai-key:}") String bolsaiKey) {
        return new BolsaiFundamentalsProvider(
                RestClient.builder().requestFactory(BrapiQuoteProvider.requestFactory()).build(),
                bolsaiBaseUrl, bolsaiKey);
    }
}
