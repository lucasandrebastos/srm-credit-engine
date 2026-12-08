package com.srm.credit_engine.domain.pricing;

import java.util.Locale;
import java.util.Optional;

public enum CurrencyCode {
    BRL,
    USD;

    /**
     * Moeda de pagamento informada pelo cliente. Ausente significa BRL: o título é emitido em reais.
     *
     * @throws IllegalArgumentException se informada e não suportada
     */
    public static CurrencyCode paymentCurrencyOf(String raw) {
        return raw == null || raw.isBlank() ? BRL : parse(raw, "paymentCurrency");
    }

    /**
     * Código informado pelo cliente; aceita espaços e minúsculas.
     *
     * @param field nome do campo de entrada, usado na mensagem de erro
     * @throws IllegalArgumentException se não suportado
     */
    public static CurrencyCode parse(String raw, String field) {
        return find(raw).orElseThrow(() -> new IllegalArgumentException(field + " must be BRL or USD"));
    }

    /** Versão que não lança exceção, para quem precisa classificar entrada livre (ex.: tags de métrica). */
    public static Optional<CurrencyCode> find(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (CurrencyCode code : values()) {
            if (code.name().equals(normalized)) {
                return Optional.of(code);
            }
        }
        return Optional.empty();
    }
}
