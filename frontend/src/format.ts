import type { Currency, Decimal, IsoInstant, ReceivableType } from './api/types'

export const RECEIVABLE_TYPE_LABELS: Record<ReceivableType, string> = {
  DUPLICATA_MERCANTIL: 'Duplicata mercantil',
  CHEQUE_PRE_DATADO: 'Cheque pré-datado',
}

// O extrato filtra por dia de São Paulo; a exibição usa o mesmo fuso para ficar coerente.
const dateTime = new Intl.DateTimeFormat('pt-BR', {
  dateStyle: 'short',
  timeStyle: 'short',
  timeZone: 'America/Sao_Paulo',
})

export function formatDateTime(value: IsoInstant): string {
  return dateTime.format(new Date(value))
}

// Intl.NumberFormat aceita string decimal e a formata com exatidão (sem passar por double), então
// "12345678901234567.89" não perde centavos. É só apresentação: nenhuma conta é feita aqui.
type Formattable = Intl.StringNumericLiteral

const money = {
  BRL: new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }),
  USD: new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'USD' }),
} satisfies Record<Currency, Intl.NumberFormat>

const percent = new Intl.NumberFormat('pt-BR', { style: 'percent', maximumFractionDigits: 4 })

export function formatMoney(value: Decimal, currency: Currency): string {
  return money[currency].format(value as Formattable)
}

/** "0.015" → "1,5%". */
export function formatRate(value: Decimal): string {
  return percent.format(value as Formattable)
}
