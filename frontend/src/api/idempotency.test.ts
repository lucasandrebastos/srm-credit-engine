import { describe, expect, it } from 'vitest'
import { type OperatorForm, resolveIntent, withReceivable } from './idempotency'

const form: OperatorForm = {
  assignorName: 'Cedente Alfa',
  type: 'DUPLICATA_MERCANTIL',
  faceValue: '100000.00',
  dueDate: '2027-03-07',
  paymentCurrency: 'BRL',
}

function sequentialKeys() {
  let n = 0
  return () => `key-${++n}`
}

describe('resolveIntent', () => {
  it('reuses the same key for the same operation (double click / retry)', () => {
    const keys = sequentialKeys()
    const first = resolveIntent(null, form, keys)

    const retry = resolveIntent(first, { ...form }, keys)

    expect(retry).toBe(first)
    expect(retry.idempotencyKey).toBe('key-1')
  })

  it('keeps the registered receivable on retry so it is not registered twice', () => {
    const keys = sequentialKeys()
    const registered = withReceivable(resolveIntent(null, form, keys), 42)

    const retry = resolveIntent(registered, form, keys)

    expect(retry.receivableId).toBe(42)
    expect(retry.idempotencyKey).toBe('key-1')
  })

  it('changing only the currency keeps the receivable and issues a new key', () => {
    const keys = sequentialKeys()
    const registered = withReceivable(resolveIntent(null, form, keys), 42)

    const usd = resolveIntent(registered, { ...form, paymentCurrency: 'USD' }, keys)

    expect(usd.receivableId).toBe(42)
    expect(usd.idempotencyKey).toBe('key-2')
  })

  it('changing receivable data starts a new operation without a receivable', () => {
    const keys = sequentialKeys()
    const registered = withReceivable(resolveIntent(null, form, keys), 42)

    const other = resolveIntent(registered, { ...form, faceValue: '50000.00' }, keys)

    expect(other.receivableId).toBeUndefined()
    expect(other.idempotencyKey).toBe('key-2')
  })

  it('ignores surrounding whitespace in typed fields', () => {
    const keys = sequentialKeys()
    const first = resolveIntent(null, form, keys)

    const padded = resolveIntent(first, { ...form, assignorName: '  Cedente Alfa ' }, keys)

    expect(padded).toBe(first)
  })

  it('generates real UUIDs by default', () => {
    expect(resolveIntent(null, form).idempotencyKey).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/,
    )
  })
})
