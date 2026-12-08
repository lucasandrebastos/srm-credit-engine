/**
 * Espelho do contrato HTTP do backend (ver /v3/api-docs).
 *
 * Valores monetários e taxas chegam como string decimal ("92859.94"). O frontend nunca converte
 * para number nem faz conta com eles: todo cálculo financeiro é do backend.
 */
export type Decimal = string

/** Data de calendário ISO (yyyy-MM-dd). */
export type IsoDate = string

/** Instante ISO-8601 em UTC. */
export type IsoInstant = string

export const RECEIVABLE_TYPES = ['DUPLICATA_MERCANTIL', 'CHEQUE_PRE_DATADO'] as const
export type ReceivableType = (typeof RECEIVABLE_TYPES)[number]

export const CURRENCIES = ['BRL', 'USD'] as const
export type Currency = (typeof CURRENCIES)[number]

export interface SimulationRequest {
  faceValue: Decimal
  type: ReceivableType
  dueDate: IsoDate
  paymentCurrency: Currency
}

export interface SimulationResult {
  termMonths: number
  faceValue: Decimal
  spreadRate: Decimal
  presentValue: Decimal
  discountAmount: Decimal
  paymentCurrency: Currency
  fxRateApplied: Decimal | null
  convertedPresentValue: Decimal | null
}

export interface RegisterReceivableRequest {
  assignorName: string
  type: ReceivableType
  faceValue: Decimal
  dueDate: IsoDate
}

export interface Receivable {
  id: number
  assignorName: string
  type: ReceivableType
  faceValue: Decimal
  dueDate: IsoDate
  status: 'PENDING' | 'SETTLED'
  createdAt: IsoInstant
}

export interface SettleRequest {
  receivableId: number
  paymentCurrency: Currency
}

export interface Settlement {
  settlementId: number
  receivableId: number
  status: string
  paymentCurrency: Currency
  termMonths: number
  baseRate: Decimal
  spreadRate: Decimal
  fxRateId: number | null
  fxRateUsed: Decimal
  presentValueBrl: Decimal
  discountAmountBrl: Decimal
  settledAmount: Decimal
  settledAt: IsoInstant
}

export interface StatementFilters {
  from?: IsoDate
  to?: IsoDate
  assignor?: string
  currency?: Currency
  page: number
  size: number
}

export interface StatementEntry {
  settlementId: number
  receivableId: number
  assignorName: string
  receivableType: ReceivableType
  faceValue: Decimal
  dueDate: IsoDate
  paymentCurrency: Currency
  termMonths: number
  baseRate: Decimal
  spreadRate: Decimal
  fxRateUsed: Decimal
  presentValueBrl: Decimal
  discountAmountBrl: Decimal
  settledAmount: Decimal
  settledAt: IsoInstant
}

export interface StatementPage {
  content: StatementEntry[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

/** Corpo de erro RFC 7807 (application/problem+json) devolvido pelo backend. */
export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  errors?: Record<string, string>
}
