export type ProblemBody = {
  title?: string
  detail?: string
  status?: number
  errors?: Record<string, string>
}

export type AuthResponse = {
  accessToken: string
  tokenType: string
  userId: string
  email: string
}

export type Wallet = {
  walletId: string
  userId: string
  email: string
  balance: number
  currency: string
  createdAt: string
}

export type ReconciliationStatus = 'BALANCED' | 'DRIFT_DETECTED'

export type Reconciliation = {
  walletId: string
  currency: string
  storedBalance: number
  computedBalance: number
  drift: number
  status: ReconciliationStatus
  ledgerEntryCount: number
}

export type Transfer = {
  transferId: string
  senderWalletId: string
  receiverWalletId: string
  amount: number
  status: string
  description: string | null
  createdAt: string
}

export type LedgerEntryType = 'DEBIT' | 'CREDIT'

export type LedgerEntry = {
  ledgerEntryId: string
  transferId: string
  type: LedgerEntryType
  amount: number
  balanceAfter: number
  description: string | null
  createdAt: string
}

export type Page<T> = {
  content: T[]
  page: {
    totalElements: number
    totalPages: number
    size: number
    number: number
  }
}

export type TransferResult = {
  transfer: Transfer
  replayed: boolean
  requestId: string | null
}
