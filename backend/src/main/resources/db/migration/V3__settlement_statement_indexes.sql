-- Índices do extrato de liquidações (GET /api/v1/settlements).
-- A consulta sempre ordena por (settled_at DESC, id DESC) para paginação estável.

-- Período (com ou sem outros filtros) + ordenação, sem sort em memória.
CREATE INDEX idx_settlements_settled_at_id
    ON settlements (settled_at DESC, id DESC);

-- Moeda + período + ordenação. Moeda sozinha (2 valores) não é seletiva; como prefixo, é.
CREATE INDEX idx_settlements_currency_settled_at_id
    ON settlements (payment_currency, settled_at DESC, id DESC);

-- Substituídos pelos compostos acima.
DROP INDEX idx_settlements_settled_at;
DROP INDEX idx_settlements_payment_currency;
