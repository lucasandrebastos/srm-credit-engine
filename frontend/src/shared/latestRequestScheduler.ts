export type RequestState<Res> =
  | { status: 'idle' }
  /** `result` é o último valor válido, exibido esmaecido enquanto o novo é buscado. */
  | { status: 'loading'; result: Res | null }
  | { status: 'success'; result: Res }
  | { status: 'error'; error: unknown }

export type RequestFn<Req, Res> = (request: Req, signal: AbortSignal) => Promise<Res>

export interface LatestRequestScheduler<Req> {
  /**
   * Novo pedido; null = nada a buscar (limpa o resultado). `delayMs` sobrescreve o padrão: 0 para
   * cliques (página, filtro de lista), o padrão para digitação.
   */
  schedule(request: Req | null, delayMs?: number): void
  /** Refaz o último pedido (ex.: após falha de rede) sem esperar nova interação. */
  retry(): void
  dispose(): void
}

export const DEFAULT_DEBOUNCE_MS = 300

/**
 * "Só a última requisição vale", sem React, para ser testável com timers falsos. Usado pela
 * simulação ao digitar e pelo extrato filtrado.
 *
 * - debounce: só chama a API depois de `delayMs` sem novo pedido;
 * - novo pedido aborta a requisição em andamento (economiza backend);
 * - a resposta só é aplicada se ainda for a requisição corrente. O abort sozinho não basta: uma
 *   resposta que já chegou e está na fila de microtasks não é cancelada por ele.
 */
export function createLatestRequestScheduler<Req, Res>(
  run: RequestFn<Req, Res>,
  onChange: (state: RequestState<Res>) => void,
  defaultDelayMs = DEFAULT_DEBOUNCE_MS,
): LatestRequestScheduler<Req> {
  let timer: ReturnType<typeof setTimeout> | undefined
  let current: AbortController | undefined
  let lastResult: Res | null = null
  let lastRequest: Req | null = null

  function cancel() {
    clearTimeout(timer)
    timer = undefined
    current?.abort()
    current = undefined
  }

  function start(request: Req) {
    const controller = new AbortController()
    current = controller
    run(request, controller.signal).then(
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

  function schedule(request: Req | null, delayMs = defaultDelayMs) {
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
    retry: () => schedule(lastRequest, 0),
    dispose: cancel,
  }
}
