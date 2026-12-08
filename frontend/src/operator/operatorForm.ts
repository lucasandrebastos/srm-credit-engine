import type { OperatorForm } from '../api/idempotency'
import type { Currency, Decimal, ReceivableType, SimulationRequest } from '../api/types'

/** O que está nos campos da tela, exatamente como digitado. */
export interface FormValues {
  assignorName: string
  faceValue: string
  dueDate: string
  type: ReceivableType
  paymentCurrency: Currency
}

export const EMPTY_FORM: FormValues = {
  assignorName: '',
  faceValue: '',
  dueDate: '',
  type: 'DUPLICATA_MERCANTIL',
  paymentCurrency: 'BRL',
}

// Mesmo limite do backend: @Digits(integer = 17, fraction = 2).
const AMOUNT = /^\d{1,17}(\.\d{1,2})?$/
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/

/**
 * Normaliza o valor digitado para a string decimal que a API espera ("1234,5" → "1234.5").
 * Só troca a vírgula decimal: não converte para number e não aceita separador de milhar.
 * Devolve null enquanto o valor não estiver completo ou não for positivo.
 */
export function normalizeAmount(raw: string): Decimal | null {
  const value = raw.trim().replace(',', '.')
  if (!AMOUNT.test(value) || !/[1-9]/.test(value)) {
    return null
  }
  return value
}

/**
 * Pedido de simulação, ou null se o formulário ainda está incompleto. Evita disparar requisições
 * que o backend recusaria por formato enquanto o operador digita; regras de negócio (vencimento no
 * passado, por exemplo) continuam sendo do backend.
 */
export function toSimulationRequest(values: FormValues): SimulationRequest | null {
  const faceValue = normalizeAmount(values.faceValue)
  if (faceValue === null || !ISO_DATE.test(values.dueDate)) {
    return null
  }
  return { faceValue, type: values.type, dueDate: values.dueDate, paymentCurrency: values.paymentCurrency }
}

/** Dados para liquidar, ou null se falta algo obrigatório. */
export function toOperatorForm(values: FormValues): OperatorForm | null {
  const simulation = toSimulationRequest(values)
  const assignorName = values.assignorName.trim()
  if (simulation === null || assignorName === '') {
    return null
  }
  return { ...simulation, assignorName }
}
