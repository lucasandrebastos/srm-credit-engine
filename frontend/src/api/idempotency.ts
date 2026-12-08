import type { Currency, RegisterReceivableRequest } from './types'

/** O que o operador preencheu no painel: dados do recebível + moeda de pagamento. */
export interface OperatorForm extends RegisterReceivableRequest {
  paymentCurrency: Currency
}

/**
 * Intenção de liquidar o que está no formulário. Sobrevive a duplo clique e a retry:
 *
 * - mesma operação (mesmo formulário) → mesma Idempotency-Key, então o backend devolve a
 *   liquidação original em vez de criar outra;
 * - o cadastro do recebível NÃO é idempotente no backend, então o id já cadastrado fica guardado
 *   aqui: um retry após falha liquida esse recebível em vez de cadastrar outro;
 * - trocar só a moeda mantém o recebível e gera chave nova (mesma chave + outro pedido = 422);
 * - trocar dados do recebível é outra operação: intenção nova, sem recebível.
 *
 * Depois de uma liquidação bem-sucedida, quem chama descarta a intenção.
 */
export interface SettlementIntent {
  readonly receivableFingerprint: string
  readonly settlementFingerprint: string
  readonly idempotencyKey: string
  readonly receivableId?: number
}

export type KeyGenerator = () => string

const defaultKeyGenerator: KeyGenerator = () => crypto.randomUUID()

export function resolveIntent(
  current: SettlementIntent | null,
  form: OperatorForm,
  newKey: KeyGenerator = defaultKeyGenerator,
): SettlementIntent {
  const receivableFingerprint = [
    form.assignorName.trim(),
    form.type,
    form.faceValue.trim(),
    form.dueDate,
  ].join('|')
  const settlementFingerprint = `${receivableFingerprint}|${form.paymentCurrency}`

  if (current?.receivableFingerprint !== receivableFingerprint) {
    return { receivableFingerprint, settlementFingerprint, idempotencyKey: newKey() }
  }
  if (current.settlementFingerprint !== settlementFingerprint) {
    return { ...current, settlementFingerprint, idempotencyKey: newKey() }
  }
  return current
}

export function withReceivable(intent: SettlementIntent, receivableId: number): SettlementIntent {
  return { ...intent, receivableId }
}
