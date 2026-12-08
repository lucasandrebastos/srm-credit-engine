import type { OperatorForm } from '../api/idempotency'
import type { Currency, Decimal, ReceivableType, SimulationRequest } from '../api/types'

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

const AMOUNT = /^\d{1,17}(\.\d{1,2})?$/
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/

export function normalizeAmount(raw: string): Decimal | null {
  const value = raw.trim().replace(',', '.')
  if (!AMOUNT.test(value) || !/[1-9]/.test(value)) {
    return null
  }
  return value
}

export function toSimulationRequest(values: FormValues): SimulationRequest | null {
  const faceValue = normalizeAmount(values.faceValue)
  if (faceValue === null || !ISO_DATE.test(values.dueDate)) {
    return null
  }
  return { faceValue, type: values.type, dueDate: values.dueDate, paymentCurrency: values.paymentCurrency }
}

export function toOperatorForm(values: FormValues): OperatorForm | null {
  const simulation = toSimulationRequest(values)
  const assignorName = values.assignorName.trim()
  if (simulation === null || assignorName === '') {
    return null
  }
  return { ...simulation, assignorName }
}
