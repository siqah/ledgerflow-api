import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { getTransactions, getTransfer, getWallet, reconcileWallet } from '../api/client'
import { useAuth } from '../auth/AuthProvider'
import { TransactionTable } from '../components/TransactionTable'
import { TransferDetail } from '../components/TransferDetail'
import { TransferForm } from '../components/TransferForm'
import { WalletOverview } from '../components/WalletOverview'
import type { LedgerEntryType } from '../api/types'

const PAGE_SIZE = 8

export function DashboardPage() {
  const { user, logout } = useAuth()
  const [page, setPage] = useState(0)
  const [type, setType] = useState<'ALL' | LedgerEntryType>('ALL')
  const [selectedTransferId, setSelectedTransferId] = useState<string | null>(null)

  const walletQuery = useQuery({ queryKey: ['wallet'], queryFn: getWallet })
  const reconcileQuery = useQuery({
    queryKey: ['reconcile'],
    queryFn: reconcileWallet,
    refetchInterval: 15_000,
  })
  const transactionsQuery = useQuery({
    queryKey: ['transactions', page, type],
    queryFn: () =>
      getTransactions({
        page,
        size: PAGE_SIZE,
        type: type === 'ALL' ? undefined : type,
      }),
  })
  const transferQuery = useQuery({
    queryKey: ['transfer', selectedTransferId],
    queryFn: () => getTransfer(selectedTransferId as string),
    enabled: selectedTransferId != null,
  })

  return (
    <div className="min-h-screen">
      <header className="border-b border-line/80 bg-card/80 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-4">
          <Link to="/" className="font-serif text-2xl italic tracking-tight">
            LedgerFlow
          </Link>
          <div className="flex items-center gap-4 text-sm">
            <span className="hidden text-ink/70 sm:inline">{user?.email}</span>
            <button type="button" onClick={logout} className="rounded-md border border-line px-3 py-1.5 hover:bg-paper">
              Log out
            </button>
          </div>
        </div>
      </header>
      <main className="mx-auto grid max-w-6xl gap-6 px-4 py-8 lg:grid-cols-[360px_1fr]">
        <div className="space-y-6">
          {walletQuery.isLoading && <p className="text-sm text-ink/60">Loading wallet…</p>}
          {walletQuery.error && (
            <p role="alert" className="text-sm text-copper">
              {walletQuery.error instanceof Error ? walletQuery.error.message : 'Could not load the wallet.'}
            </p>
          )}
          {walletQuery.data && (
            <WalletOverview
              wallet={walletQuery.data}
              reconciliation={reconcileQuery.data}
              reconcileError={
                reconcileQuery.error instanceof Error ? reconcileQuery.error.message : undefined
              }
            />
          )}
          <TransferForm />
        </div>
        <TransactionTable
          page={transactionsQuery.data}
          isLoading={transactionsQuery.isLoading}
          type={type}
          onTypeChange={(next) => {
            setType(next)
            setPage(0)
          }}
          onPageChange={setPage}
          onSelect={setSelectedTransferId}
        />
      </main>
      {selectedTransferId && (
        <TransferDetail
          transfer={transferQuery.data}
          isLoading={transferQuery.isLoading}
          error={transferQuery.error instanceof Error ? transferQuery.error.message : undefined}
          onClose={() => setSelectedTransferId(null)}
        />
      )}
    </div>
  )
}
