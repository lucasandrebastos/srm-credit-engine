import { useEffect, useReducer, useRef } from 'react'
import { fetchStatement } from '../api/client'
import { CURRENCIES, type StatementEntry, type StatementFilters, type StatementPage } from '../api/types'
import { formatDateTime, formatMoney, RECEIVABLE_TYPE_LABELS } from '../format'
import { describeError } from '../shared/errorMessages'
import { useLatestRequest } from '../shared/useLatestRequest'
import {
  INITIAL_STATEMENT_QUERY,
  type StatementFilterValues,
  statementDelay,
  statementQueryReducer,
  toStatementFilters,
} from './statementQuery'

/** @param refreshKey muda quando há liquidação nova: rebusca a página atual. */
export function StatementGrid({ refreshKey }: { refreshKey: number }) {
  const [query, dispatch] = useReducer(statementQueryReducer, INITIAL_STATEMENT_QUERY)
  const { state, retry } = useLatestRequest<StatementFilters, StatementPage>(
    fetchStatement,
    toStatementFilters(query),
    statementDelay,
  )

  // Rebusca só quando refreshKey muda de fato (idempotente sob o duplo efeito do StrictMode).
  const seenRefreshKey = useRef(refreshKey)
  useEffect(() => {
    if (seenRefreshKey.current === refreshKey) return
    seenRefreshKey.current = refreshKey
    retry()
  }, [refreshKey, retry])

  const filter = (name: keyof StatementFilterValues) => (event: { target: { value: string } }) =>
    dispatch({ type: 'filter', name, value: event.target.value })

  const page = state.status === 'success' || state.status === 'loading' ? state.result : null
  const error = state.status === 'error' ? describeError(state.error) : null

  return (
    <section className="panel" aria-labelledby="statement-title">
      <h2 id="statement-title">Extrato de liquidações</h2>

      <div className="filters">
        <label className="field">
          <span>De</span>
          <input type="date" value={query.filters.from} onChange={filter('from')} />
        </label>
        <label className="field">
          <span>Até</span>
          <input type="date" value={query.filters.to} onChange={filter('to')} />
        </label>
        <label className="field">
          <span>Cedente</span>
          <input value={query.filters.assignor} onChange={filter('assignor')} placeholder="contém…" />
        </label>
        <label className="field">
          <span>Moeda</span>
          <select value={query.filters.currency} onChange={filter('currency')}>
            <option value="">Todas</option>
            {CURRENCIES.map((currency) => (
              <option key={currency}>{currency}</option>
            ))}
          </select>
        </label>
        <button type="button" className="secondary" onClick={() => dispatch({ type: 'clear' })}>
          Limpar filtros
        </button>
      </div>

      {error && (
        <p className="alert error" role="alert">
          {error.message}{' '}
          {error.retryable && (
            <button type="button" className="secondary" onClick={retry}>
              Recarregar
            </button>
          )}
        </p>
      )}

      {page !== null && (
        <>
          <div className={`table-wrap${state.status === 'loading' ? ' stale' : ''}`} aria-busy={state.status === 'loading'}>
            <table>
              <thead>
                <tr>
                  <th>#</th>
                  <th>Liquidado em</th>
                  <th>Cedente</th>
                  <th>Tipo</th>
                  <th className="num">Valor de face</th>
                  <th className="num">Prazo</th>
                  <th className="num">Valor líquido (BRL)</th>
                  <th className="num">Câmbio</th>
                  <th className="num">Valor pago</th>
                </tr>
              </thead>
              <tbody>
                {page.content.length === 0 ? (
                  <tr>
                    <td colSpan={9} className="muted empty">
                      Nenhuma liquidação para estes filtros.
                    </td>
                  </tr>
                ) : (
                  page.content.map((entry) => <StatementRow key={entry.settlementId} entry={entry} />)
                )}
              </tbody>
            </table>
          </div>

          <nav className="pagination" aria-label="Paginação do extrato">
            <button
              type="button"
              className="secondary"
              disabled={page.page === 0}
              onClick={() => dispatch({ type: 'page', page: page.page - 1 })}
            >
              Anterior
            </button>
            <span>
              Página {page.totalPages === 0 ? 0 : page.page + 1} de {page.totalPages} · {page.totalElements}{' '}
              {page.totalElements === 1 ? 'liquidação' : 'liquidações'}
            </span>
            <button
              type="button"
              className="secondary"
              disabled={page.page + 1 >= page.totalPages}
              onClick={() => dispatch({ type: 'page', page: page.page + 1 })}
            >
              Próxima
            </button>
          </nav>
        </>
      )}
      {page === null && state.status === 'loading' && <p className="muted">Carregando…</p>}
    </section>
  )
}

function StatementRow({ entry }: { entry: StatementEntry }) {
  return (
    <tr>
      <td>{entry.settlementId}</td>
      <td>{formatDateTime(entry.settledAt)}</td>
      <td>{entry.assignorName}</td>
      <td>{RECEIVABLE_TYPE_LABELS[entry.receivableType]}</td>
      <td className="num money">{formatMoney(entry.faceValue, 'BRL')}</td>
      <td className="num">{entry.termMonths}m</td>
      <td className="num money">{formatMoney(entry.presentValueBrl, 'BRL')}</td>
      <td className="num money">{entry.paymentCurrency === 'USD' ? entry.fxRateUsed : '—'}</td>
      <td className="num money">{formatMoney(entry.settledAmount, entry.paymentCurrency)}</td>
    </tr>
  )
}
