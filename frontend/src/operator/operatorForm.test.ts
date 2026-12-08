import { describe, expect, it } from 'vitest'
import { EMPTY_FORM, normalizeAmount, toOperatorForm, toSimulationRequest } from './operatorForm'

describe('normalizeAmount', () => {
  it.each([
    ['100000.00', '100000.00'],
    [' 1234,5 ', '1234.5'],
    ['0.01', '0.01'],
    ['12345678901234567.89', '12345678901234567.89'],
  ])('accepts %j as %j', (raw, expected) => {
    expect(normalizeAmount(raw)).toBe(expected)
  })

  it.each(['', '0', '0.00', '-10', '1.234', '1,000.50', '1e3', 'abc', '123456789012345678'])(
    'rejects %j',
    (raw) => {
      expect(normalizeAmount(raw)).toBeNull()
    },
  )
})

describe('form conversion', () => {
  const filled = { ...EMPTY_FORM, assignorName: ' Cedente ', faceValue: '1000,00', dueDate: '2027-03-07' }

  it('simulation needs only value and due date', () => {
    expect(toSimulationRequest({ ...filled, assignorName: '' })).toEqual({
      faceValue: '1000.00',
      type: 'DUPLICATA_MERCANTIL',
      dueDate: '2027-03-07',
      paymentCurrency: 'BRL',
    })
    expect(toSimulationRequest({ ...filled, dueDate: '' })).toBeNull()
  })

  it('settlement also needs the assignor, trimmed', () => {
    expect(toOperatorForm(filled)?.assignorName).toBe('Cedente')
    expect(toOperatorForm({ ...filled, assignorName: '   ' })).toBeNull()
  })
})
