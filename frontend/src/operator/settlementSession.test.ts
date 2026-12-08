import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import type { OperatorForm } from '../api/idempotency'
import type { Receivable, Settlement } from '../api/types'
import { createSettlementSession, type SettlementApi } from './settlementSession'

const form: OperatorForm = {
  assignorName: 'Cedente Alfa',
  type: 'DUPLICATA_MERCANTIL',
  faceValue: '100000.00',
  dueDate: '2027-03-07',
  paymentCurrency: 'BRL',
}

const receivable = (id: number) => ({ id }) as Receivable
const settlement = (settlementId: number) => ({ settlementId }) as Settlement
const networkError = () => new ApiError(0, { title: 'Network error' })

function sequentialKeys() {
  let n = 0
  return () => `key-${++n}`
}

function fakeApi(): SettlementApi & {
  registerReceivable: ReturnType<typeof vi.fn<SettlementApi['registerReceivable']>>
  settle: ReturnType<typeof vi.fn<SettlementApi['settle']>>
} {
  let nextReceivable = 1
  return {
    registerReceivable: vi.fn(async () => receivable(nextReceivable++)),
    settle: vi.fn(async () => settlement(500)),
  }
}

describe('settlement session', () => {
  it('registers the receivable and settles it with the intent key', async () => {
    const api = fakeApi()
    const session = createSettlementSession(api, sequentialKeys())

    await expect(session.submit(form)).resolves.toEqual(settlement(500))

    expect(api.registerReceivable).toHaveBeenCalledWith({
      assignorName: 'Cedente Alfa',
      type: 'DUPLICATA_MERCANTIL',
      faceValue: '100000.00',
      dueDate: '2027-03-07',
    })
    expect(api.settle).toHaveBeenCalledWith({ receivableId: 1, paymentCurrency: 'BRL' }, 'key-1')
  })

  it('double click while in flight sends a single operation', async () => {
    const api = fakeApi()
    const session = createSettlementSession(api, sequentialKeys())

    const first = session.submit(form)
    const second = session.submit(form)

    expect(second).toBe(first)
    await first
    expect(api.registerReceivable).toHaveBeenCalledOnce()
    expect(api.settle).toHaveBeenCalledOnce()
  })

  it('retry after a lost settle response reuses the receivable and the key', async () => {
    const api = fakeApi()
    api.settle.mockRejectedValueOnce(networkError())
    const session = createSettlementSession(api, sequentialKeys())

    await expect(session.submit(form)).rejects.toBeInstanceOf(ApiError)
    await session.submit(form)

    expect(api.registerReceivable).toHaveBeenCalledOnce()
    expect(api.settle).toHaveBeenNthCalledWith(1, { receivableId: 1, paymentCurrency: 'BRL' }, 'key-1')
    expect(api.settle).toHaveBeenNthCalledWith(2, { receivableId: 1, paymentCurrency: 'BRL' }, 'key-1')
  })

  it('switching currency after a failure settles the same receivable with a new key', async () => {
    const api = fakeApi()
    api.settle.mockRejectedValueOnce(new ApiError(503, { type: 'urn:srm:problem:fx-rate-unavailable' }))
    const session = createSettlementSession(api, sequentialKeys())

    await expect(session.submit({ ...form, paymentCurrency: 'USD' })).rejects.toBeInstanceOf(ApiError)
    await session.submit(form)

    expect(api.registerReceivable).toHaveBeenCalledOnce()
    expect(api.settle).toHaveBeenLastCalledWith({ receivableId: 1, paymentCurrency: 'BRL' }, 'key-2')
  })

  it('a failed registration is retried as registration, never settling without a receivable', async () => {
    const api = fakeApi()
    api.registerReceivable.mockRejectedValueOnce(networkError())
    const session = createSettlementSession(api, sequentialKeys())

    await expect(session.submit(form)).rejects.toBeInstanceOf(ApiError)
    expect(api.settle).not.toHaveBeenCalled()

    await session.submit(form)
    expect(api.registerReceivable).toHaveBeenCalledTimes(2)
    expect(api.settle).toHaveBeenCalledWith({ receivableId: 1, paymentCurrency: 'BRL' }, 'key-1')
  })

  it('after success, the next submit is a new operation', async () => {
    const api = fakeApi()
    const session = createSettlementSession(api, sequentialKeys())

    await session.submit(form)
    await session.submit(form)

    expect(api.registerReceivable).toHaveBeenCalledTimes(2)
    expect(api.settle).toHaveBeenLastCalledWith({ receivableId: 2, paymentCurrency: 'BRL' }, 'key-2')
  })
})
