package com.srm.credit_engine.application.port.out;

/**
 * Porta para o provedor externo de cotações (origem). A fonte de verdade da precificação é a taxa
 * persistida via {@link FxRateProvider}; este cliente só alimenta o cadastro de taxas.
 * Implementações podem ser lentas ou falhar: quem chama aplica timeout e retry.
 */
public interface FxQuoteClient {

    FxQuote fetchQuote(String baseCurrency, String quoteCurrency);
}
