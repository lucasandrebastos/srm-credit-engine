package com.srm.credit_engine.domain.fx;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Porta para o provedor externo de cotações (origem). A fonte de verdade da precificação é a taxa
 * persistida via {@link FxRateProvider}; este cliente só alimenta o cadastro de taxas.
 * Implementações podem ser lentas ou falhar: quem chama aplica timeout e retry.
 */
public interface FxQuoteClient {

    FxQuote fetchQuote(String baseCurrency, String quoteCurrency);

    /** rate = quantas unidades de quoteCurrency valem 1 baseCurrency; quotedAt = vigência na origem. */
    record FxQuote(String baseCurrency, String quoteCurrency, BigDecimal rate, Instant quotedAt) {
    }
}
