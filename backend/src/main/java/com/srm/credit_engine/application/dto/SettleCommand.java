package com.srm.credit_engine.application.dto;

/**
 * Pedido de liquidação. O instante não faz parte do comando: ele é definido pelo relógio do servidor
 * (SPEC item 4), pois determina o prazo e a taxa de câmbio vigente e não pode ser escolhido pelo cliente.
 */
public record SettleCommand(
        String idempotencyKey,
        Long receivableId,
        String paymentCurrency) {
}
