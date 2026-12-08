import { type ReactNode, useState } from 'react'
import { fingerprintsOf } from '../api/idempotency'
import { CURRENCIES, RECEIVABLE_TYPES, type Settlement, type SimulationResult } from '../api/types'
import { formatDateTime, formatMoney, formatRate, RECEIVABLE_TYPE_LABELS } from '../format'
import { describeError } from '../shared/errorMessages'
import { useSettlement, useSimulation } from './hooks'
import { EMPTY_FORM, type FormValues, toOperatorForm, toSimulationRequest } from './operatorForm'

/** @param onSettled avisa quem exibe o extrato que há liquidação nova. */
export function OperatorPanel({ onSettled }: { onSettled?: (settlement: Settlement) => void }) {
  const [values, setValues] = useState<FormValues>(EMPTY_FORM)
  const simulation = useSimulation(toSimulationRequest(values))
  const settlement = useSettlement(onSettled)

  const form = toOperatorForm(values)
  const alreadySettled =
    settlement.state.status === 'success' &&
    form !== null &&
    fingerprintsOf(form).settlementFingerprint === settlement.state.settlementFingerprint
  const submitting = settlement.state.status === 'submitting'
  const settleError = settlement.state.status === 'error' ? describeError(settlement.state.error) : null

  function field<K extends keyof FormValues>(name: K) {
    return (event: { target: { value: string } }) =>
      setValues((current) => ({ ...current, [name]: event.target.value as FormValues[K] }))
  }

  return (
    <section className="panel" aria-labelledby="operator-title">
      <h2 id="operator-title">Simular e liquidar</h2>

      <form
        className="operator-form"
        onSubmit={(event) => {
          event.preventDefault()
          if (form !== null && !submitting && !alreadySettled) void settlement.submit(form)
        }}
      >
        <Field label="Cedente" error={settleError?.fieldErrors.assignorName}>
          <input value={values.assignorName} onChange={field('assignorName')} maxLength={160} required />
        </Field>
        <Field label="Valor de face (R$)" error={settleError?.fieldErrors.faceValue}>
          <input
            value={values.faceValue}
            onChange={field('faceValue')}
            inputMode="decimal"
            placeholder="100000.00"
            required
          />
        </Field>
        <Field label="Vencimento" error={settleError?.fieldErrors.dueDate}>
          <input type="date" value={values.dueDate} onChange={field('dueDate')} required />
        </Field>
        <Field label="Tipo">
          <select value={values.type} onChange={field('type')}>
            {RECEIVABLE_TYPES.map((type) => (
              <option key={type} value={type}>
                {RECEIVABLE_TYPE_LABELS[type]}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Moeda de pagamento">
          <select value={values.paymentCurrency} onChange={field('paymentCurrency')}>
            {CURRENCIES.map((currency) => (
              <option key={currency}>{currency}</option>
            ))}
          </select>
        </Field>

        <div className="actions">
          <button type="submit" disabled={form === null || submitting || alreadySettled}>
            {submitting ? 'Liquidando…' : settleError?.retryable ? 'Tentar de novo' : 'Liquidar'}
          </button>
          {alreadySettled && (
            <button type="button" className="secondary" onClick={settlement.reset}>
              Nova operação com os mesmos dados
            </button>
          )}
        </div>
      </form>

      <SimulationView simulation={simulation} />

      {settleError && (
        <p className="alert error" role="alert">
          {settleError.message}
        </p>
      )}
      {settlement.state.status === 'success' && (
        <p className="alert success" role="status">
          Liquidação #{settlement.state.settlement.settlementId} registrada:{' '}
          <strong className="money">
            {formatMoney(settlement.state.settlement.settledAmount, settlement.state.settlement.paymentCurrency)}
          </strong>{' '}
          em {formatDateTime(settlement.state.settlement.settledAt)}.
        </p>
      )}
    </section>
  )
}

function Field({ label, error, children }: { label: string; error?: string; children: ReactNode }) {
  return (
    <label className="field">
      <span>{label}</span>
      {children}
      {error && <small className="field-error">{error}</small>}
    </label>
  )
}

function SimulationView({ simulation: { state, retry } }: { simulation: ReturnType<typeof useSimulation> }) {
  if (state.status === 'idle') {
    return <p className="simulation muted">Preencha valor e vencimento para simular.</p>
  }
  if (state.status === 'error') {
    const error = describeError(state.error)
    return (
      <p className="simulation alert error" role="alert">
        {error.message}{' '}
        {error.retryable && (
          <button type="button" className="secondary" onClick={retry}>
            Recalcular
          </button>
        )}
      </p>
    )
  }
  if (state.result === null) {
    return <p className="simulation muted">Calculando…</p>
  }
  return <SimulationResultView result={state.result} stale={state.status === 'loading'} />
}

function SimulationResultView({ result, stale }: { result: SimulationResult; stale: boolean }) {
  const usd = result.paymentCurrency === 'USD' && result.convertedPresentValue !== null
  return (
    <dl className={`simulation${stale ? ' stale' : ''}`} aria-busy={stale}>
      <div>
        <dt>Prazo</dt>
        <dd>{result.termMonths} {result.termMonths === 1 ? 'mês' : 'meses'}</dd>
      </div>
      <div>
        <dt>Spread do tipo (a.m.)</dt>
        <dd>{formatRate(result.spreadRate)}</dd>
      </div>
      <div>
        <dt>Deságio</dt>
        <dd className="money">{formatMoney(result.discountAmount, 'BRL')}</dd>
      </div>
      <div>
        <dt>Valor líquido</dt>
        <dd className="money highlight">{formatMoney(result.presentValue, 'BRL')}</dd>
      </div>
      {usd && result.fxRateApplied !== null && result.convertedPresentValue !== null && (
        <>
          <div>
            <dt>Câmbio USD/BRL</dt>
            <dd className="money">{result.fxRateApplied}</dd>
          </div>
          <div>
            <dt>Valor líquido em USD</dt>
            <dd className="money highlight">{formatMoney(result.convertedPresentValue, 'USD')}</dd>
          </div>
        </>
      )}
    </dl>
  )
}
