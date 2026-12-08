export type Decimal = string

export type IsoDate = string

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

export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  errors?: Record<string, string>
}
