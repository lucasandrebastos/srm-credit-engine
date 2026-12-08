import type { Currency, StatementFilters } from '../api/types'
import { DEFAULT_DEBOUNCE_MS } from '../shared/latestRequestScheduler'

export const PAGE_SIZE = 20

export interface StatementFilterValues {
  from: string
  to: string
  assignor: string
  currency: '' | Currency
}

export interface StatementQueryState {
  filters: StatementFilterValues
  page: number
}

export const INITIAL_STATEMENT_QUERY: StatementQueryState = {
  filters: { from: '', to: '', assignor: '', currency: '' },
  page: 0,
}

export type StatementQueryAction =
  | { type: 'filter'; name: keyof StatementFilterValues; value: string }
  | { type: 'page'; page: number }
  | { type: 'clear' }

export function statementQueryReducer(
  state: StatementQueryState,
  action: StatementQueryAction,
): StatementQueryState {
  switch (action.type) {
    case 'filter':
      return { filters: { ...state.filters, [action.name]: action.value }, page: 0 }
    case 'page':
      return { ...state, page: Math.max(0, action.page) }
    case 'clear':
      return INITIAL_STATEMENT_QUERY
  }
}

export function toStatementFilters({ filters, page }: StatementQueryState): StatementFilters {
  const assignor = filters.assignor.trim()
  return {
    ...(filters.from && { from: filters.from }),
    ...(filters.to && { to: filters.to }),
    ...(assignor && { assignor }),
    ...(filters.currency && { currency: filters.currency }),
    page,
    size: PAGE_SIZE,
  }
}

export function statementDelay(previous: StatementFilters | null, next: StatementFilters): number {
  return previous !== null && previous.assignor !== next.assignor ? DEFAULT_DEBOUNCE_MS : 0
}
