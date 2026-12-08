import type { Currency, Decimal, IsoInstant, ReceivableType } from './api/types'

export const RECEIVABLE_TYPE_LABELS: Record<ReceivableType, string> = {
  DUPLICATA_MERCANTIL: 'Duplicata mercantil',
  CHEQUE_PRE_DATADO: 'Cheque pré-datado',
}

const dateTime = new Intl.DateTimeFormat('pt-BR', {
  dateStyle: 'short',
  timeStyle: 'short',
  timeZone: 'America/Sao_Paulo',
})

export function formatDateTime(value: IsoInstant): string {
  return dateTime.format(new Date(value))
}

type Formattable = Intl.StringNumericLiteral

const money = {
  BRL: new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }),
  USD: new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'USD' }),
} satisfies Record<Currency, Intl.NumberFormat>

const percent = new Intl.NumberFormat('pt-BR', { style: 'percent', maximumFractionDigits: 4 })

export function formatMoney(value: Decimal, currency: Currency): string {
  return money[currency].format(value as Formattable)
}

export function formatRate(value: Decimal): string {
  return percent.format(value as Formattable)
}
