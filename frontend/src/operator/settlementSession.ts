import {
  type KeyGenerator,
  type OperatorForm,
  type SettlementIntent,
  resolveIntent,
  withReceivable,
} from '../api/idempotency'
import type { Receivable, RegisterReceivableRequest, Settlement, SettleRequest } from '../api/types'

export interface SettlementApi {
  registerReceivable(body: RegisterReceivableRequest): Promise<Receivable>
  settle(body: SettleRequest, idempotencyKey: string): Promise<Settlement>
}

export interface SettlementSession {
  submit(form: OperatorForm): Promise<Settlement>
}

export function createSettlementSession(api: SettlementApi, newKey?: KeyGenerator): SettlementSession {
  let intent: SettlementIntent | null = null
  let inFlight: Promise<Settlement> | null = null

  async function run(form: OperatorForm): Promise<Settlement> {
    intent = resolveIntent(intent, form, newKey)

    let receivableId = intent.receivableId
    if (receivableId === undefined) {
      const receivable = await api.registerReceivable({
        assignorName: form.assignorName,
        type: form.type,
        faceValue: form.faceValue,
        dueDate: form.dueDate,
      })
      receivableId = receivable.id
      intent = withReceivable(intent, receivableId)
    }

    const settlement = await api.settle(
      { receivableId, paymentCurrency: form.paymentCurrency },
      intent.idempotencyKey,
    )
    intent = null
    return settlement
  }

  return {
    submit(form) {
      if (inFlight === null) {
        inFlight = run(form).finally(() => {
          inFlight = null
        })
      }
      return inFlight
    },
  }
}
