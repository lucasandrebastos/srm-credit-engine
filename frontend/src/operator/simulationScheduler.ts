import type { SimulationRequest, SimulationResult } from '../api/types'

export type SimulationState =
  | { status: 'idle' }
  /** `result` é o último valor válido, exibido esmaecido enquanto o novo é calculado. */
  | { status: 'loading'; result: SimulationResult | null }
  | { status: 'success'; result: SimulationResult }
  | { status: 'error'; error: unknown }

export type SimulateFn = (request: SimulationRequest, signal: AbortSignal) => Promise<SimulationResult>

export interface SimulationScheduler {
  /** Novo conteúdo do formulário; null = incompleto (limpa o resultado). */
  schedule(request: SimulationRequest | null): void
  /** Refaz o último pedido (ex.: após falha de rede) sem esperar nova digitação. */
  retry(): void
  dispose(): void
}

export const SIMULATION_DEBOUNCE_MS = 300

/**
 * Simulação "ao digitar" sem React, para ser testável com timers falsos.
 *
 * - debounce: só chama a API depois de `delayMs` sem nova digitação;
 * - nova digitação aborta a requisição em andamento (economiza backend);
 * - a resposta só é aplicada se ainda for a requisição corrente. O abort sozinho não basta: uma
 *   resposta que já chegou e está na fila de microtasks não é cancelada por ele.
 */
export function createSimulationScheduler(
  simulate: SimulateFn,
  onChange: (state: SimulationState) => void,
  delayMs = SIMULATION_DEBOUNCE_MS,
): SimulationScheduler {
  let timer: ReturnType<typeof setTimeout> | undefined
  let current: AbortController | undefined
  let lastResult: SimulationResult | null = null
  let lastRequest: SimulationRequest | null = null

  function cancel() {
    clearTimeout(timer)
    timer = undefined
    current?.abort()
    current = undefined
  }

  function start(request: SimulationRequest) {
    const controller = new AbortController()
    current = controller
    simulate(request, controller.signal).then(
      (result) => {
        if (current !== controller) return
        current = undefined
        lastResult = result
        onChange({ status: 'success', result })
      },
      (error: unknown) => {
        if (current !== controller) return
        current = undefined
        // Um valor antigo ao lado de um erro induziria o operador a erro.
        lastResult = null
        onChange({ status: 'error', error })
      },
    )
  }

  function schedule(request: SimulationRequest | null) {
    cancel()
    lastRequest = request
    if (request === null) {
      lastResult = null
      onChange({ status: 'idle' })
      return
    }
    onChange({ status: 'loading', result: lastResult })
    timer = setTimeout(() => {
      timer = undefined
      start(request)
    }, delayMs)
  }

  return {
    schedule,
    retry: () => schedule(lastRequest),
    dispose: cancel,
  }
}
