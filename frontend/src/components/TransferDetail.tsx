import { useEffect } from 'react'
import type { Transfer } from '../api/types'
import { formatMoney, formatWhen } from '../lib/format'

export function TransferDetail({
  transfer,
  isLoading,
  error,
  onClose,
}: {
  transfer?: Transfer
  isLoading: boolean
  error?: string
  onClose: () => void
}) {
  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        onClose()
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  return (
    <div className="fixed inset-0 z-20 flex items-end justify-center bg-ink/40 p-4 sm:items-center" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="transfer-detail-title"
        className="w-full max-w-lg rounded-2xl border border-line bg-card p-6 shadow-card"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="flex items-start justify-between gap-4">
          <h2 id="transfer-detail-title" className="font-serif text-3xl tracking-tight">
            Transfer
          </h2>
          <button type="button" onClick={onClose} className="rounded-md border border-line px-2 py-1 text-sm">
            Close
          </button>
        </div>
        {isLoading && <p className="mt-6 text-sm text-ink/60">Loading transfer…</p>}
        {error && <p className="mt-6 text-sm text-copper">{error}</p>}
        {transfer && (
          <dl className="mt-6 space-y-3 text-sm">
            <Row label="Status" value={transfer.status} />
            <Row label="Amount" value={formatMoney(transfer.amount)} />
            <Row label="Reference" value={transfer.description?.trim() || '—'} />
            <Row label="When" value={formatWhen(transfer.createdAt)} />
            <Row label="Transfer ID" value={transfer.transferId} mono />
            <Row label="From wallet" value={transfer.senderWalletId} mono />
            <Row label="To wallet" value={transfer.receiverWalletId} mono />
          </dl>
        )}
      </div>
    </div>
  )
}

function Row({ label, value, mono = false }: { label: string; value: string; mono?: boolean }) {
  return (
    <div className="grid grid-cols-[120px_1fr] gap-3 border-b border-line/80 pb-3">
      <dt className="text-ink/50">{label}</dt>
      <dd className={mono ? 'break-all font-mono text-xs' : ''}>{value}</dd>
    </div>
  )
}
