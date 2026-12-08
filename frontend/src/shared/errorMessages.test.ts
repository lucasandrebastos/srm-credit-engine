import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/client'
import { describeError } from './errorMessages'

const problem = (status: number, code: string, extra = {}) =>
  new ApiError(status, { status, type: `urn:srm:problem:${code}`, ...extra })

describe('describeError', () => {
  it('network failure is retryable and says retrying does not duplicate', () => {
    const error = describeError(new ApiError(0, {}))
    expect(error.retryable).toBe(true)
    expect(error.message).toContain('sem duplicar')
  })

  it('validation errors expose per-field messages', () => {
    const error = describeError(
      problem(400, 'invalid-request', { detail: 'Validation failed', errors: { faceValue: 'must be greater than 0' } }),
    )
    expect(error.fieldErrors).toEqual({ faceValue: 'must be greater than 0' })
    expect(error.retryable).toBe(false)
  })

  it.each([
    [409, 'receivable-already-settled', 'já foi liquidado', false],
    [422, 'idempotency-key-reused', 'outros dados', false],
    [503, 'fx-rate-unavailable', 'cotação', true],
    [503, 'fx-provider-unavailable', 'câmbio indisponível', true],
  ])('%i %s → "%s" (retryable: %s)', (status, code, text, retryable) => {
    const error = describeError(problem(status, code))
    expect(error.message).toContain(text)
    expect(error.retryable).toBe(retryable)
  })

  it('gateway errors without a problem body mean the server is unreachable', () => {
    const error = describeError(new ApiError(502, { title: 'Bad Gateway' }))
    expect(error.message).toContain('Servidor indisponível')
    expect(error.retryable).toBe(true)
  })

  it('unknown errors fall back to a generic message', () => {
    expect(describeError(new TypeError('x')).message).toContain('Erro inesperado')
    expect(describeError(new ApiError(500, {})).retryable).toBe(true)
  })
})
