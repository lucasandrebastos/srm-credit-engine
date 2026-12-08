import { ApiError } from '../api/client'

export interface DisplayError {
  message: string
  fieldErrors: Record<string, string>
  /** true quando repetir a mesma operação é seguro e pode resolver (rede, indisponibilidade). */
  retryable: boolean
}

const PROBLEM_PREFIX = 'urn:srm:problem:'

/** Texto para o operador, decidido pelo `type` do problem (contrato estável), não pelo `detail`. */
export function describeError(error: unknown): DisplayError {
  if (!(error instanceof ApiError)) {
    return { message: 'Erro inesperado. Tente novamente.', fieldErrors: {}, retryable: true }
  }
  const code = error.problem.type?.startsWith(PROBLEM_PREFIX)
    ? error.problem.type.slice(PROBLEM_PREFIX.length)
    : undefined
  const result = (message: string, retryable = false): DisplayError => ({
    message,
    fieldErrors: error.fieldErrors,
    retryable,
  })

  if (error.status === 0) {
    return result(
      'Sem resposta do servidor. Tentar de novo é seguro: a mesma operação é reenviada, sem duplicar.',
      true,
    )
  }
  switch (code) {
    case 'invalid-request':
      return result(error.problem.detail ?? 'Dados inválidos. Verifique os campos.')
    case 'not-found':
      return result('Recebível não encontrado.')
    case 'receivable-already-settled':
      return result('Este recebível já foi liquidado.')
    case 'idempotency-key-reused':
      return result('Esta operação já foi enviada com outros dados. Altere o formulário e liquide de novo.')
    case 'fx-rate-unavailable':
      return result('Sem cotação USD/BRL vigente. Atualize a cotação ou liquide em BRL.', true)
    case 'fx-provider-unavailable':
      return result('Provedor de câmbio indisponível no momento. Tente novamente em instantes.', true)
    default:
      // Sem problem+json do backend: proxy/gateway sem conseguir falar com ele.
      if (error.status === 502 || error.status === 503 || error.status === 504) {
        return result('Servidor indisponível no momento. Tente novamente em instantes.', true)
      }
      return result(`Erro inesperado no servidor (HTTP ${error.status}). Tente novamente.`, error.status >= 500)
  }
}
