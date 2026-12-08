import { useCallback, useEffect, useRef, useState } from 'react'
import {
  createLatestRequestScheduler,
  type LatestRequestScheduler,
  type RequestFn,
  type RequestState,
} from './latestRequestScheduler'

/**
 * Adaptador React do scheduler: a lógica de debounce/cancelamento vive (e é testada) lá.
 *
 * @param request pedido atual; null = nada a buscar. Comparado por conteúdo (JSON), não por
 *   referência, porque o objeto é recriado a cada render.
 * @param delayFor atraso para a mudança de `previous` para `next` (padrão: debounce de digitação).
 */
export function useLatestRequest<Req, Res>(
  run: RequestFn<Req, Res>,
  request: Req | null,
  delayFor?: (previous: Req | null, next: Req) => number | undefined,
): { state: RequestState<Res>; retry: () => void } {
  const [state, setState] = useState<RequestState<Res>>({ status: 'idle' })
  const scheduler = useRef<LatestRequestScheduler<Req> | null>(null)
  const previous = useRef<Req | null>(null)
  const delayForRef = useRef(delayFor)
  useEffect(() => {
    delayForRef.current = delayFor
  })

  useEffect(() => {
    const created = createLatestRequestScheduler(run, setState)
    scheduler.current = created
    return () => created.dispose()
  }, [run])

  const key = request === null ? null : JSON.stringify(request)
  useEffect(() => {
    const next = key === null ? null : (JSON.parse(key) as Req)
    const delay = next === null ? undefined : delayForRef.current?.(previous.current, next)
    previous.current = next
    scheduler.current?.schedule(next, delay)
  }, [key])

  // Estável: quem usa pode declará-lo como dependência de efeito sem disparos extras.
  const retry = useCallback(() => scheduler.current?.retry(), [])

  return { state, retry }
}
