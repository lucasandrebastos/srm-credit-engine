package com.srm.credit_engine.application.port.out;

public interface FxQuoteClient {

    FxQuote fetchQuote(String baseCurrency, String quoteCurrency);
}
