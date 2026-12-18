import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getTransactions, getWallet, reconcileWallet } from '../api/client'
import { AuthProvider } from '../auth/AuthProvider'
import { writeSession } from '../auth/storage'
import { DashboardPage } from './DashboardPage'

vi.mock('../api/client', () => ({
  getWallet: vi.fn(),
  reconcileWallet: vi.fn(),
  getTransactions: vi.fn(),
  getTransfer: vi.fn(),
  createTransfer: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
  login: vi.fn(),
  register: vi.fn(),
}))

describe('DashboardPage', () => {
  beforeEach(() => {
    writeSession({ token: 'token', email: 'ada@example.com' })
    vi.mocked(getWallet).mockResolvedValue({
      walletId: '11111111-1111-4111-8111-111111111111',
      userId: 'user-1',
      email: 'ada@example.com',
      balance: 850,
      currency: 'USD',
      createdAt: '2026-01-01T00:00:00Z',
    })
    vi.mocked(reconcileWallet).mockResolvedValue({
      walletId: '11111111-1111-4111-8111-111111111111',
      currency: 'USD',
      storedBalance: 850,
      computedBalance: 850,
      drift: 0,
      status: 'BALANCED',
      ledgerEntryCount: 2,
    })
    vi.mocked(getTransactions).mockResolvedValue({
      content: [],
      page: { totalElements: 0, totalPages: 0, size: 8, number: 0 },
    })
  })

  it('shows the live balance and reconciliation badge', async () => {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
          <AuthProvider>
            <DashboardPage />
          </AuthProvider>
        </MemoryRouter>
      </QueryClientProvider>,
    )

    expect(await screen.findByText('$850.00')).toBeInTheDocument()
    expect(await screen.findByText('Balanced')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Replay last request' })).toBeDisabled()
  })
})
