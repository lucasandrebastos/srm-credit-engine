import { useEffect, useRef, useState } from 'react'
import { registerReceivable, settle, simulate } from '../api/client'
import { fingerprintsOf, type OperatorForm } from '../api/idempotency'
import type { Settlement, SimulationRequest } from '../api/types'
import { createSettlementSession } from './settlementSession'
import { createSimulationScheduler, type SimulationScheduler, type SimulationState } from './simulationScheduler'

/** Adaptador React do scheduler: a lógica de debounce/cancelamento vive (e é testada) lá. */
export function useSimulation(request: SimulationRequest | null): {
  state: SimulationState
  retry: () => void
} {
  const [state, setState] = useState<SimulationState>({ status: 'idle' })
  const scheduler = useRef<SimulationScheduler | null>(null)

  useEffect(() => {
    const created = createSimulationScheduler(simulate, setState)
    scheduler.current = created
    return () => created.dispose()
  }, [])

  // O objeto muda a cada render; a string só muda quando o conteúdo muda.
  const key = request === null ? null : JSON.stringify(request)
  useEffect(() => {
    scheduler.current?.schedule(key === null ? null : (JSON.parse(key) as SimulationRequest))
  }, [key])

  return { state, retry: () => scheduler.current?.retry() }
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
