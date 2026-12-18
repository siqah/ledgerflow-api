import { useState } from 'react'
import type { Reconciliation, Wallet } from '../api/types'
import { formatMoney } from '../lib/format'

export function WalletOverview({
  wallet,
  reconciliation,
  reconcileError,
}: {
  wallet: Wallet
  reconciliation?: Reconciliation
  reconcileError?: string
}) {
  const [copied, setCopied] = useState(false)

  async function copyWalletId() {
    try {
      await navigator.clipboard.writeText(wallet.walletId)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1600)
    } catch {
      setCopied(false)
    }
  }

  return (
    <section className="overflow-hidden rounded-2xl border border-line bg-card shadow-card">
      <div className="border-b border-line bg-ink px-5 py-4 text-paper">
        <p className="font-mono text-[11px] uppercase tracking-[0.18em] text-paper/60">Available balance</p>
        <p className="mt-2 font-serif text-5xl tracking-tight tabular-nums">{formatMoney(wallet.balance, wallet.currency)}</p>
        <p className="mt-1 text-sm text-paper/70">{wallet.currency} · {wallet.email}</p>
      </div>
      <div className="space-y-4 px-5 py-4">
        <div>
          <div className="flex items-center justify-between gap-3">
            <p className="text-xs uppercase tracking-[0.14em] text-ink/50">Wallet ID</p>
            <button
              type="button"
              onClick={copyWalletId}
              className="shrink-0 rounded-md border border-line px-3 py-1.5 text-xs font-medium hover:bg-paper"
            >
              {copied ? 'Copied' : 'Copy'}
            </button>
          </div>
          <p className="mt-1 break-all font-mono text-xs leading-5 text-ink">{wallet.walletId}</p>
        </div>
        <ReconciliationBadge reconciliation={reconciliation} error={reconcileError} currency={wallet.currency} />
      </div>
    </section>
  )
}

function ReconciliationBadge({
  reconciliation,
  error,
  currency,
}: {
  reconciliation?: Reconciliation
  error?: string
  currency: string
}) {
  if (error) {
    return <p className="text-sm text-copper">Reconciliation unavailable. {error}</p>
  }
  if (!reconciliation) {
    return <p className="text-sm text-ink/60">Checking the ledger…</p>
  }

  const balanced = reconciliation.status === 'BALANCED'
  return (
    <div className="rounded-xl border border-line bg-paper/70 px-3 py-3">
      <div className="flex items-center gap-2">
        <span className={`h-2 w-2 rounded-full ${balanced ? 'bg-forest' : 'bg-drift'}`} />
        <p className={`text-sm font-medium ${balanced ? 'text-forest-dark' : 'text-drift'}`}>
          {balanced ? 'Balanced' : 'Drift Detected'}
        </p>
      </div>
      <p className="mt-1 text-xs leading-5 text-ink/65">
        {balanced
          ? `Stored balance matches ${reconciliation.ledgerEntryCount} immutable ledger ${reconciliation.ledgerEntryCount === 1 ? 'entry' : 'entries'}.`
          : `Stored ${formatMoney(reconciliation.storedBalance, currency)} vs ledger ${formatMoney(reconciliation.computedBalance, currency)} · drift ${formatMoney(reconciliation.drift, currency)}.`}
      </p>
    </div>
  )
}
