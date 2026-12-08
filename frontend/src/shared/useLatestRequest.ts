import { useCallback, useEffect, useRef, useState } from 'react'
import {
  createLatestRequestScheduler,
  type LatestRequestScheduler,
  type RequestFn,
  type RequestState,
} from './latestRequestScheduler'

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

  const retry = useCallback(() => scheduler.current?.retry(), [])

  return { state, retry }
}
