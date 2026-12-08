export type RequestState<Res> =
  | { status: 'idle' }
  | { status: 'loading'; result: Res | null }
  | { status: 'success'; result: Res }
  | { status: 'error'; error: unknown }

export type RequestFn<Req, Res> = (request: Req, signal: AbortSignal) => Promise<Res>

export interface LatestRequestScheduler<Req> {
  schedule(request: Req | null, delayMs?: number): void
  retry(): void
  dispose(): void
}

export const DEFAULT_DEBOUNCE_MS = 300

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
