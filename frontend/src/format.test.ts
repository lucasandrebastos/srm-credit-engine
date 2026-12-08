import { describe, expect, it } from 'vitest'
import { formatMoney, formatRate } from './format'

const normalize = (text: string) => text.replace(/\s/g, ' ')

describe('format', () => {
  it('formats money from the decimal string without losing cents', () => {
    expect(normalize(formatMoney('92859.94', 'BRL'))).toBe('R$ 92.859,94')
    expect(normalize(formatMoney('12345678901234567.89', 'BRL'))).toBe('R$ 12.345.678.901.234.567,89')
  })

  it('formats rates as percent', () => {
    expect(formatRate('0.015')).toBe('1,5%')
  })
})
