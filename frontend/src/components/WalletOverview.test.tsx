import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Reconciliation, Wallet } from '../api/types'
import { WalletOverview } from './WalletOverview'

const wallet: Wallet = {
  walletId: '11111111-1111-4111-8111-111111111111',
  userId: 'user-1',
  email: 'ada@example.com',
  balance: 1000,
  currency: 'USD',
  createdAt: '2026-01-01T00:00:00Z',
}

const balanced: Reconciliation = {
  walletId: wallet.walletId,
  currency: 'USD',
  storedBalance: 1000,
  computedBalance: 1000,
  drift: 0,
  status: 'BALANCED',
  ledgerEntryCount: 1,
}

describe('WalletOverview', () => {
  it('shows the balance, wallet id, and a balanced ledger badge', () => {
    render(<WalletOverview wallet={wallet} reconciliation={balanced} />)
    expect(screen.getByText('$1,000.00')).toBeInTheDocument()
    expect(screen.getByText(wallet.walletId)).toBeInTheDocument()
    expect(screen.getByText('Balanced')).toBeInTheDocument()
  })

  it('shows drift when the stored balance disagrees with the ledger', () => {
    render(
      <WalletOverview
        wallet={{ ...wallet, balance: 1005 }}
        reconciliation={{ ...balanced, storedBalance: 1005, drift: 5, status: 'DRIFT_DETECTED' }}
      />,
    )
    expect(screen.getByText('Drift Detected')).toBeInTheDocument()
  })

  it('copies the wallet id', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    const user = userEvent.setup()
    Object.defineProperty(navigator, 'clipboard', {
      configurable: true,
      value: { writeText },
    })
    render(<WalletOverview wallet={wallet} reconciliation={balanced} />)
    await user.click(screen.getByRole('button', { name: 'Copy' }))
    expect(writeText).toHaveBeenCalledWith(wallet.walletId)
    expect(await screen.findByRole('button', { name: 'Copied' })).toBeInTheDocument()
  })
})
