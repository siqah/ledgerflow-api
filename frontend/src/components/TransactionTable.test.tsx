import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Page, LedgerEntry } from '../api/types'
import { TransactionTable } from './TransactionTable'

const page: Page<LedgerEntry> = {
  content: [
    {
      ledgerEntryId: 'entry-1',
      transferId: 'tx-1',
      type: 'DEBIT',
      amount: 25,
      balanceAfter: 975,
      description: 'Lunch',
      createdAt: '2026-01-02T15:04:00Z',
    },
    {
      ledgerEntryId: 'entry-2',
      transferId: 'tx-2',
      type: 'CREDIT',
      amount: 1000,
      balanceAfter: 1000,
      description: 'Opening balance',
      createdAt: '2026-01-01T12:00:00Z',
    },
  ],
  page: {
    totalElements: 2,
    totalPages: 1,
    size: 8,
    number: 0,
  },
}

describe('TransactionTable', () => {
  it('filters by reference and opens the transfer', async () => {
    const onSelect = vi.fn()
    const user = userEvent.setup()
    render(
      <TransactionTable
        page={page}
        isLoading={false}
        type="ALL"
        onTypeChange={() => {}}
        onPageChange={() => {}}
        onSelect={onSelect}
      />,
    )

    expect(screen.getByRole('button', { name: 'Lunch' })).toBeInTheDocument()
    await user.type(screen.getByLabelText('Reference'), 'opening')
    expect(screen.queryByRole('button', { name: 'Lunch' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Opening balance' }))
    expect(onSelect).toHaveBeenCalledWith('tx-2')
  })

  it('requests the next page', async () => {
    const onPageChange = vi.fn()
    const user = userEvent.setup()
    render(
      <TransactionTable
        page={{ ...page, page: { ...page.page, number: 0, totalPages: 3 } }}
        isLoading={false}
        type="DEBIT"
        onTypeChange={() => {}}
        onPageChange={onPageChange}
        onSelect={() => {}}
      />,
    )
    await user.click(screen.getByRole('button', { name: 'Next' }))
    expect(onPageChange).toHaveBeenCalledWith(1)
  })
})
