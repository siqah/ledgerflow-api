import { readSession } from '../auth/storage'
import type {
  AuthResponse,
  LedgerEntry,
  LedgerEntryType,
  Page,
  ProblemBody,
  Reconciliation,
  Transfer,
  TransferResult,
  Wallet,
} from './types'

export class ApiError extends Error {
  readonly status: number
  readonly problem: ProblemBody

  constructor(message: string, status: number, problem: ProblemBody = {}) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.problem = problem
  }
}

type UnauthorizedHandler = () => void

let onUnauthorized: UnauthorizedHandler = () => {}

export function setUnauthorizedHandler(handler: UnauthorizedHandler) {
  onUnauthorized = handler
}

function apiUrl(path: string) {
  const base = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')
  return `${base}${path}`
}

function problemMessage(problem: ProblemBody, fallback: string) {
  const fieldErrors = problem.errors
    ? Object.entries(problem.errors)
        .map(([field, message]) => `${field}: ${message}`)
        .join(' ')
    : ''
  return [problem.detail, fieldErrors].filter(Boolean).join(' ') || fallback
}

async function request<T>(path: string, init: RequestInit = {}, auth = true): Promise<{ data: T; response: Response }> {
  const headers = new Headers(init.headers)
  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  if (auth) {
    const session = readSession()
    if (session) {
      headers.set('Authorization', `Bearer ${session.token}`)
    }
  }

  let response: Response
  try {
    response = await fetch(apiUrl(path), { ...init, headers })
  } catch {
    throw new ApiError('Could not reach the LedgerFlow API.', 0)
  }

  if (response.status === 204) {
    return { data: undefined as T, response }
  }

  const text = await response.text()
  const payload = text ? (JSON.parse(text) as T & ProblemBody) : ({} as T & ProblemBody)

  if (!response.ok) {
    if (response.status === 401 && auth && !path.startsWith('/api/auth/')) {
      onUnauthorized()
    }
    throw new ApiError(problemMessage(payload, response.statusText || 'Request failed'), response.status, payload)
  }

  return { data: payload, response }
}

export function register(email: string, password: string) {
  return request<AuthResponse>(
    '/api/auth/register',
    { method: 'POST', body: JSON.stringify({ email, password }) },
    false,
  ).then((result) => result.data)
}

export function login(email: string, password: string) {
  return request<AuthResponse>(
    '/api/auth/login',
    { method: 'POST', body: JSON.stringify({ email, password }) },
    false,
  ).then((result) => result.data)
}

export function getWallet() {
  return request<Wallet>('/api/wallets/me').then((result) => result.data)
}

export function reconcileWallet() {
  return request<Reconciliation>('/api/wallets/reconcile').then((result) => result.data)
}

export function getTransactions(params: { page: number; size: number; type?: LedgerEntryType }) {
  const query = new URLSearchParams({
    page: String(params.page),
    size: String(params.size),
  })
  if (params.type) {
    query.set('type', params.type)
  }
  return request<Page<LedgerEntry>>(`/api/wallets/transactions?${query}`).then((result) => result.data)
}

export function getTransfer(id: string) {
  return request<Transfer>(`/api/transfers/${id}`).then((result) => result.data)
}

export function createTransfer(input: {
  receiverWalletId: string
  amount: string
  description: string
  idempotencyKey: string
}) {
  const description = input.description.trim()
  const body = `{"receiverWalletId":${JSON.stringify(input.receiverWalletId.trim())},"amount":${input.amount},"description":${
    description ? JSON.stringify(description) : 'null'
  }}`

  return request<Transfer>('/api/transfers', {
    method: 'POST',
    body,
    headers: { 'Idempotency-Key': input.idempotencyKey },
  }).then(
    (result): TransferResult => ({
      transfer: result.data,
      replayed: result.response.headers.get('X-Idempotent-Replay') === 'true',
      requestId: result.response.headers.get('X-Request-Id'),
    }),
  )
}
