import type { Currency, StatementFilters } from '../api/types'
import { DEFAULT_DEBOUNCE_MS } from '../shared/latestRequestScheduler'

export const PAGE_SIZE = 20

/** Filtros como estão na tela; '' = sem filtro. */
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

/**
 * Trocar qualquer filtro volta para a primeira página: a página 7 de outro resultado pode nem
 * existir, e ficar nela mostraria uma lista vazia enganosa.
 */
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

/** Parâmetros da API: só os filtros preenchidos; cedente sem espaços nas pontas. */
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

/**
 * Debounce só quando o que mudou foi o texto do cedente (digitação). Página, datas e moeda são
 * cliques: buscar na hora.
 */
export function statementDelay(previous: StatementFilters | null, next: StatementFilters): number {
  return previous !== null && previous.assignor !== next.assignor ? DEFAULT_DEBOUNCE_MS : 0
}
