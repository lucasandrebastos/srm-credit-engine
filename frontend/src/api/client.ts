import type {
  ProblemDetail,
  Receivable,
  RegisterReceivableRequest,
  SettleRequest,
  Settlement,
  SimulationRequest,
  SimulationResult,
  StatementFilters,
  StatementPage,
} from './types'

/**
 * Erro de API com o corpo RFC 7807 já interpretado. `status` 0 = falha de rede (sem resposta):
 * para a liquidação isso é ambíguo (pode ter sido gravada), por isso a tela reenvia com a MESMA
 * chave de idempotência em vez de gerar outra.
 */
export class ApiError extends Error {
  readonly status: number
  readonly problem: ProblemDetail

  constructor(status: number, problem: ProblemDetail) {
    super(problem.detail ?? problem.title ?? `HTTP ${status}`)
    this.name = 'ApiError'
    this.status = status
    this.problem = problem
  }

  /** Erros de validação por campo (400), quando o backend os informa. */
  get fieldErrors(): Record<string, string> {
    return this.problem.errors ?? {}
  }
}

const BASE = '/api/v1'

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  let response: Response
  try {
    response = await fetch(BASE + path, {
      ...init,
      headers: { Accept: 'application/json', ...init.headers },
    })
  } catch (cause) {
    if (cause instanceof DOMException && cause.name === 'AbortError') {
      throw cause
    }
    throw new ApiError(0, { title: 'Network error', detail: 'Não foi possível falar com o servidor.' })
  }

  if (!response.ok) {
    throw new ApiError(response.status, await readProblem(response))
  }
  return (await response.json()) as T
}

async function readProblem(response: Response): Promise<ProblemDetail> {
  try {
    return (await response.json()) as ProblemDetail
  } catch {
    // Corpo vazio ou não-JSON (ex.: proxy fora do ar): ainda assim um erro tipado.
    return { status: response.status, title: response.statusText }
  }
}

function postJson<T>(path: string, body: unknown, headers: Record<string, string> = {}, signal?: AbortSignal) {
  return request<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify(body),
    signal,
  })
}

export function simulate(body: SimulationRequest, signal?: AbortSignal): Promise<SimulationResult> {
  return postJson('/simulations', body, {}, signal)
}

export function registerReceivable(body: RegisterReceivableRequest): Promise<Receivable> {
  return postJson('/receivables', body)
}

export function settle(body: SettleRequest, idempotencyKey: string): Promise<Settlement> {
  return postJson('/settlements', body, { 'Idempotency-Key': idempotencyKey })
}

export function fetchStatement(filters: StatementFilters, signal?: AbortSignal): Promise<StatementPage> {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(filters)) {
    if (value !== undefined && value !== '') {
      params.set(key, String(value))
    }
  }
  return request(`/settlements?${params.toString()}`, { signal })
}
