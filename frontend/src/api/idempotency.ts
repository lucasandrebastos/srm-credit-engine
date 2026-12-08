import type { Currency, RegisterReceivableRequest } from './types'

export interface OperatorForm extends RegisterReceivableRequest {
  paymentCurrency: Currency
}

export interface SettlementIntent {
  readonly receivableFingerprint: string
  readonly settlementFingerprint: string
  readonly idempotencyKey: string
  readonly receivableId?: number
}

export type KeyGenerator = () => string

const defaultKeyGenerator: KeyGenerator = () => crypto.randomUUID()

export function fingerprintsOf(form: OperatorForm) {
  const receivableFingerprint = [
    form.assignorName.trim(),
    form.type,
    form.faceValue.trim(),
    form.dueDate,
  ].join('|')
  return { receivableFingerprint, settlementFingerprint: `${receivableFingerprint}|${form.paymentCurrency}` }
}

export function resolveIntent(
  current: SettlementIntent | null,
  form: OperatorForm,
  newKey: KeyGenerator = defaultKeyGenerator,
): SettlementIntent {
  const { receivableFingerprint, settlementFingerprint } = fingerprintsOf(form)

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
