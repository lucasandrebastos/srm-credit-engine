import { describe, expect, it } from 'vitest'
import {
  INITIAL_STATEMENT_QUERY,
  PAGE_SIZE,
  statementDelay,
  statementQueryReducer,
  toStatementFilters,
} from './statementQuery'

describe('statement query', () => {
  it('changing any filter goes back to the first page', () => {
    const onPage3 = statementQueryReducer(INITIAL_STATEMENT_QUERY, { type: 'page', page: 3 })

    const filtered = statementQueryReducer(onPage3, { type: 'filter', name: 'currency', value: 'USD' })

    expect(filtered.page).toBe(0)
    expect(filtered.filters.currency).toBe('USD')
  })

  it('changing page keeps the filters', () => {
    const filtered = statementQueryReducer(INITIAL_STATEMENT_QUERY, {
      type: 'filter',
      name: 'assignor',
      value: 'Alfa',
    })

    const next = statementQueryReducer(filtered, { type: 'page', page: 1 })

    expect(next).toEqual({ filters: { ...filtered.filters }, page: 1 })
  })

  it('never goes below page 0', () => {
    expect(statementQueryReducer(INITIAL_STATEMENT_QUERY, { type: 'page', page: -1 }).page).toBe(0)
  })

  it('sends only the filled filters, with the assignor trimmed', () => {
    expect(toStatementFilters(INITIAL_STATEMENT_QUERY)).toEqual({ page: 0, size: PAGE_SIZE })

    expect(
      toStatementFilters({
        filters: { from: '2026-12-01', to: '2026-12-31', assignor: '  Alfa ', currency: 'BRL' },
        page: 2,
      }),
    ).toEqual({ from: '2026-12-01', to: '2026-12-31', assignor: 'Alfa', currency: 'BRL', page: 2, size: PAGE_SIZE })

    expect(toStatementFilters({ ...INITIAL_STATEMENT_QUERY, filters: { ...INITIAL_STATEMENT_QUERY.filters, assignor: '   ' } }))
      .not.toHaveProperty('assignor')
  })

  it('debounces only assignor typing; clicks fetch immediately', () => {
    const base = { page: 0, size: PAGE_SIZE }

    expect(statementDelay(null, base)).toBe(0)
    expect(statementDelay(base, { ...base, assignor: 'Al' })).toBeGreaterThan(0)
    expect(statementDelay({ ...base, assignor: 'Al' }, { ...base, assignor: 'Al', page: 1 })).toBe(0)
    expect(statementDelay(base, { ...base, currency: 'USD' })).toBe(0)
  })
})
