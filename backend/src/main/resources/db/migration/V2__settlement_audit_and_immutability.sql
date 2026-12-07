-- V2: liquidação auditável e imutável; o recebível passa a guardar o vencimento.
-- Ordem importa: os backfills (UPDATE em settlements) precisam rodar ANTES do trigger de imutabilidade.

-- 1. Recebível guarda o vencimento; o prazo em meses é derivado no momento da liquidação (SPEC §1.1).
ALTER TABLE receivables ADD COLUMN due_date DATE;

UPDATE receivables
   SET due_date = ((created_at AT TIME ZONE 'America/Sao_Paulo')::date
                   + make_interval(months => term_months))::date;

ALTER TABLE receivables ALTER COLUMN due_date SET NOT NULL;

-- 2. A liquidação grava todos os insumos do cálculo: prazo usado, taxa de câmbio (por FK) e hash
--    da requisição. A própria linha passa a ser o registro de idempotência.
ALTER TABLE settlements
    ADD COLUMN request_hash VARCHAR(64),
    ADD COLUMN term_months  INTEGER,
    ADD COLUMN fx_rate_id   BIGINT REFERENCES fx_rates (id);

UPDATE settlements s
   SET request_hash = k.request_hash
  FROM idempotency_keys k
 WHERE k.idempotency_key = s.idempotency_key;

UPDATE settlements s
   SET term_months = r.term_months
  FROM receivables r
 WHERE r.id = s.receivable_id;

ALTER TABLE settlements
    ALTER COLUMN request_hash SET NOT NULL,
    ALTER COLUMN term_months SET NOT NULL,
    ADD CONSTRAINT chk_settlements_term_positive CHECK (term_months > 0),
    -- BRL não usa câmbio; USD exige a taxa vigente registrada em fx_rates.
    ADD CONSTRAINT chk_settlements_fx_matches_currency CHECK (
        (payment_currency = 'BRL' AND fx_rate_id IS NULL AND fx_rate_used = 1)
        OR (payment_currency = 'USD' AND fx_rate_id IS NOT NULL)
    );

-- 3. Fontes de verdade duplicadas deixam de existir.
ALTER TABLE receivables DROP COLUMN term_months;
DROP TABLE idempotency_keys;

-- 4. Imutabilidade garantida pelo banco, valendo inclusive fora da aplicação (SPEC §3, desafio §4.1.4).
--    ERRCODE 23001 (restrict_violation) é traduzido pelo Spring como violação de integridade.
CREATE FUNCTION reject_settlement_mutation() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'settlements are append-only: % is not allowed', TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER trg_settlements_append_only
    BEFORE UPDATE OR DELETE ON settlements
    FOR EACH ROW EXECUTE FUNCTION reject_settlement_mutation();

CREATE TRIGGER trg_settlements_no_truncate
    BEFORE TRUNCATE ON settlements
    FOR EACH STATEMENT EXECUTE FUNCTION reject_settlement_mutation();
