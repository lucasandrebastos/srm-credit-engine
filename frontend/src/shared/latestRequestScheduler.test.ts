import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { SimulationRequest, SimulationResult } from '../api/types'
import { createLatestRequestScheduler, type RequestState } from './latestRequestScheduler'

const request = (faceValue: string): SimulationRequest => ({
  faceValue,
  type: 'DUPLICATA_MERCANTIL',
  dueDate: '2027-03-07',
  paymentCurrency: 'BRL',
})

const result = (presentValue: string): SimulationResult => ({
  termMonths: 3,
  faceValue: '0',
  spreadRate: '0.015',
  presentValue,
  discountAmount: '0',
  paymentCurrency: 'BRL',
  fxRateApplied: null,
  convertedPresentValue: null,
})

/** Simulação controlada pelo teste: cada chamada fica pendente até resolve/reject. */
function controllableSimulate() {
  const calls: {
    request: SimulationRequest
    signal: AbortSignal
    resolve: (value: SimulationResult) => void
    reject: (error: unknown) => void
  }[] = []
  const simulate = vi.fn((req: SimulationRequest, signal: AbortSignal) =>
    new Promise<SimulationResult>((resolve, reject) => calls.push({ request: req, signal, resolve, reject })),
  )
  return { simulate, calls }
}

function setup() {
  const { simulate, calls } = controllableSimulate()
  const states: RequestState<SimulationResult>[] = []
  const scheduler = createLatestRequestScheduler(simulate, (state) => states.push(state), 300)
  return { simulate, calls, states, scheduler, last: () => states.at(-1) }
}

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

describe('latest request scheduler', () => {
  it('debounces typing: only the last value is sent, once', () => {
    const { simulate, scheduler } = setup()

    scheduler.schedule(request('1'))
    vi.advanceTimersByTime(100)
    scheduler.schedule(request('10'))
    vi.advanceTimersByTime(299)
    expect(simulate).not.toHaveBeenCalled()

    vi.advanceTimersByTime(1)
    expect(simulate).toHaveBeenCalledOnce()
    expect(simulate.mock.calls[0]?.[0].faceValue).toBe('10')
  })

  it('aborts the in-flight request and ignores its late response (out of order)', async () => {
    const { calls, scheduler, last } = setup()

    scheduler.schedule(request('100'))
    vi.advanceTimersByTime(300)
    scheduler.schedule(request('200'))
    vi.advanceTimersByTime(300)
    expect(calls[0]?.signal.aborted).toBe(true)

    // A resposta nova chega primeiro; a antiga chega depois e não pode sobrescrever.
    calls[1]?.resolve(result('180.00'))
    await vi.waitFor(() => expect(last()).toEqual({ status: 'success', result: result('180.00') }))
    calls[0]?.resolve(result('90.00'))
    await Promise.resolve()

    expect(last()).toEqual({ status: 'success', result: result('180.00') })
  })

  it('keeps showing the previous result as stale while recalculating', async () => {
    const { calls, scheduler, last } = setup()
    scheduler.schedule(request('100'))
    vi.advanceTimersByTime(300)
    calls[0]?.resolve(result('90.00'))
    await vi.waitFor(() => expect(last()?.status).toBe('success'))

    scheduler.schedule(request('200'))

    expect(last()).toEqual({ status: 'loading', result: result('90.00') })
  })

  it('reports errors without keeping a stale value next to them', async () => {
    const { calls, scheduler, last } = setup()
    scheduler.schedule(request('100'))
    vi.advanceTimersByTime(300)
    calls[0]?.resolve(result('90.00'))
    await vi.waitFor(() => expect(last()?.status).toBe('success'))

    scheduler.schedule(request('200'))
    vi.advanceTimersByTime(300)
    calls[1]?.reject(new Error('boom'))
    await vi.waitFor(() => expect(last()?.status).toBe('error'))
    scheduler.schedule(request('300'))

    expect(last()).toEqual({ status: 'loading', result: null })
  })

  it('retry resends the last request after an error, without new typing', async () => {
    const { simulate, calls, scheduler, last } = setup()
    scheduler.schedule(request('100'))
    vi.advanceTimersByTime(300)
    calls[0]?.reject(new Error('offline'))
    await vi.waitFor(() => expect(last()?.status).toBe('error'))

    scheduler.retry()
    vi.advanceTimersByTime(300)

    expect(simulate).toHaveBeenCalledTimes(2)
    expect(simulate.mock.calls[1]?.[0]).toEqual(request('100'))
  })

  it('a per-call delay of 0 sends immediately (clicks) and still cancels pending typing', () => {
    const { simulate, scheduler } = setup()
    scheduler.schedule(request('typing'))

    scheduler.schedule(request('click'), 0)
    vi.advanceTimersByTime(0)

    expect(simulate).toHaveBeenCalledOnce()
    expect(simulate.mock.calls[0]?.[0].faceValue).toBe('click')
  })

  it('an incomplete form clears the result and cancels pending work', () => {
    const { simulate, scheduler, last } = setup()
    scheduler.schedule(request('100'))

    scheduler.schedule(null)
    vi.advanceTimersByTime(1000)

    expect(simulate).not.toHaveBeenCalled()
    expect(last()).toEqual({ status: 'idle' })
  })

  it('dispose cancels the pending timer and the in-flight request', () => {
    const { simulate, calls, scheduler } = setup()
    scheduler.schedule(request('100'))
    vi.advanceTimersByTime(300)
    scheduler.schedule(request('200'))

    scheduler.dispose()
    vi.advanceTimersByTime(1000)

    expect(simulate).toHaveBeenCalledOnce()
    expect(calls[0]?.signal.aborted).toBe(true)
  })
})
