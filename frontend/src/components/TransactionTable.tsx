import { useMemo, useState } from 'react'
import type { LedgerEntry, LedgerEntryType, Page } from '../api/types'
import { formatMoney, formatWhen } from '../lib/format'

type TypeFilter = 'ALL' | LedgerEntryType

export function TransactionTable({
  page,
  isLoading,
  type,
  onTypeChange,
  onPageChange,
  onSelect,
}: {
  page?: Page<LedgerEntry>
  isLoading: boolean
  type: TypeFilter
  onTypeChange: (type: TypeFilter) => void
  onPageChange: (page: number) => void
  onSelect: (transferId: string) => void
}) {
  const [referenceQuery, setReferenceQuery] = useState('')
  const rows = useMemo(() => {
    const content = page?.content ?? []
    const needle = referenceQuery.trim().toLowerCase()
    if (!needle) {
      return content
    }
    return content.filter((entry) =>
      `${entry.description ?? ''} ${entry.transferId}`.toLowerCase().includes(needle),
    )
  }, [page, referenceQuery])

  return (
    <section className="rounded-2xl border border-line bg-card shadow-card">
      <div className="flex flex-col gap-4 border-b border-line px-5 py-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h2 className="font-serif text-2xl tracking-tight">Ledger</h2>
          <p className="text-xs text-ink/55">Newest entries first. Reference filter applies to this page.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {(['ALL', 'DEBIT', 'CREDIT'] as const).map((option) => (
            <button
              key={option}
              type="button"
              aria-pressed={type === option}
              onClick={() => onTypeChange(option)}
              className={`rounded-full px-3 py-1 text-xs font-medium ${
                type === option ? 'bg-ink text-paper' : 'border border-line text-ink/70 hover:bg-paper'
              }`}
            >
              {option === 'ALL' ? 'All' : option === 'DEBIT' ? 'Debits' : 'Credits'}
            </button>
          ))}
        </div>
      </div>
      <div className="px-5 py-3">
        <label className="block text-xs font-medium uppercase tracking-[0.14em] text-ink/45">
          Reference
          <input
            value={referenceQuery}
            onChange={(event) => setReferenceQuery(event.target.value)}
            placeholder="Description or transfer ID"
            className="mt-1.5 w-full rounded-md border border-line bg-paper/40 px-3 py-2 text-sm font-normal normal-case tracking-normal outline-none ring-forest/30 focus:ring-2"
          />
        </label>
      </div>
      <div className="overflow-x-auto">
        <table className="w-full min-w-[640px] text-left text-sm">
          <thead className="border-y border-line bg-paper/60 text-[11px] uppercase tracking-[0.14em] text-ink/50">
            <tr>
              <th className="px-5 py-2 font-medium">Type</th>
              <th className="px-3 py-2 font-medium">Amount</th>
              <th className="px-3 py-2 font-medium">Reference</th>
              <th className="px-5 py-2 font-medium">When</th>
            </tr>
          </thead>
          <tbody>
            {isLoading && (
              <tr>
                <td colSpan={4} className="px-5 py-8 text-ink/50">
                  Loading ledger entries…
                </td>
              </tr>
            )}
            {!isLoading && rows.length === 0 && (
              <tr>
                <td colSpan={4} className="px-5 py-8 text-ink/50">
                  No ledger entries on this page.
                </td>
              </tr>
            )}
            {!isLoading &&
              rows.map((entry) => (
                <tr key={entry.ledgerEntryId} className="border-b border-line/80 last:border-0">
                  <td className="px-5 py-3">
                    <span
                      className={`rounded-full px-2 py-0.5 text-[11px] font-medium ${
                        entry.type === 'DEBIT' ? 'bg-copper/10 text-copper' : 'bg-forest/10 text-forest-dark'
                      }`}
                    >
                      {entry.type}
                    </span>
                  </td>
                  <td className="px-3 py-3 font-mono tabular-nums">{formatMoney(entry.amount)}</td>
                  <td className="px-3 py-3">
                    <button
                      type="button"
                      onClick={() => onSelect(entry.transferId)}
                      className="text-left underline-offset-4 hover:underline"
                    >
                      {entry.description?.trim() || 'View transfer'}
                    </button>
                  </td>
                  <td className="px-5 py-3 text-ink/70">{formatWhen(entry.createdAt)}</td>
                </tr>
              ))}
          </tbody>
        </table>
      </div>
      <div className="flex items-center justify-between border-t border-line px-5 py-3 text-sm">
        <p className="text-ink/60">
          Page {(page?.page.number ?? 0) + 1} of {Math.max(page?.page.totalPages ?? 1, 1)}
        </p>
        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => onPageChange((page?.page.number ?? 0) - 1)}
            disabled={!page || page.page.number <= 0}
            className="rounded-md border border-line px-3 py-1.5 disabled:opacity-40"
          >
            Previous
          </button>
          <button
            type="button"
            onClick={() => onPageChange((page?.page.number ?? 0) + 1)}
            disabled={!page || page.page.number + 1 >= page.page.totalPages}
            className="rounded-md border border-line px-3 py-1.5 disabled:opacity-40"
          >
            Next
          </button>
        </div>
      </div>
    </section>
  )
}
