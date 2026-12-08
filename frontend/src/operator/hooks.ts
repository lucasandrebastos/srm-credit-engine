import { useState } from 'react'
import { registerReceivable, settle, simulate } from '../api/client'
import { fingerprintsOf, type OperatorForm } from '../api/idempotency'
import type { Settlement, SimulationRequest, SimulationResult } from '../api/types'
import { useLatestRequest } from '../shared/useLatestRequest'
import { createSettlementSession } from './settlementSession'

/** Simulação ao digitar: debounce + cancelamento ficam no scheduler compartilhado. */
export function useSimulation(request: SimulationRequest | null) {
  return useLatestRequest<SimulationRequest, SimulationResult>(simulate, request)
}

export type SettlementState =
  | { status: 'idle' }
  | { status: 'submitting' }
  | { status: 'success'; settlement: Settlement; settlementFingerprint: string }
  | { status: 'error'; error: unknown }

export function useSettlement() {
  const [state, setState] = useState<SettlementState>({ status: 'idle' })
  const [session] = useState(() => createSettlementSession({ registerReceivable, settle }))

  async function submit(form: OperatorForm) {
    setState({ status: 'submitting' })
    try {
      const settlement = await session.submit(form)
      setState({ status: 'success', settlement, settlementFingerprint: fingerprintsOf(form).settlementFingerprint })
    } catch (error) {
      setState({ status: 'error', error })
    }
  }

  return { state, submit, reset: () => setState({ status: 'idle' }) }
}
