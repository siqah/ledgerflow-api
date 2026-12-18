import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createTransfer } from '../api/client'
import { TransferForm } from './TransferForm'

vi.mock('../api/client', () => ({
  createTransfer: vi.fn(),
}))

const transfer = {
  transferId: 'tx-77',
  senderWalletId: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa',
  receiverWalletId: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb',
  amount: 25,
  status: 'COMPLETED',
  description: 'Lunch',
  createdAt: '2026-01-01T00:00:00Z',
}

function renderForm() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <TransferForm />
    </QueryClientProvider>,
  )
}

describe('TransferForm', () => {
  beforeEach(() => {
    vi.mocked(createTransfer).mockReset()
  })

  it('rejects an invalid wallet id before sending', async () => {
    const user = userEvent.setup()
    renderForm()
    await user.type(screen.getByLabelText('Amount'), '10')
    await user.click(screen.getByRole('button', { name: 'Send transfer' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Receiver wallet ID must be a UUID.')
    expect(createTransfer).not.toHaveBeenCalled()
  })

  it('reuses the same idempotency key when replaying the last request', async () => {
    vi.mocked(createTransfer)
      .mockResolvedValueOnce({ transfer, replayed: false, requestId: 'req-1' })
      .mockResolvedValueOnce({ transfer, replayed: true, requestId: 'req-2' })
    const user = userEvent.setup()
    renderForm()

    const key = screen.getByTestId('idempotency-key').textContent?.trim()
    expect(key).toMatch(/^[0-9a-f-]{36}$/i)

    await user.type(screen.getByLabelText('Receiver wallet ID'), transfer.receiverWalletId)
    await user.type(screen.getByLabelText('Amount'), '25.00')
    await user.type(screen.getByLabelText('Reference'), 'Lunch')
    await user.click(screen.getByRole('button', { name: 'Send transfer' }))
    expect(await screen.findByRole('status')).toHaveTextContent('tx-77')

    await user.click(screen.getByRole('button', { name: 'Replay last request' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Idempotent replay accepted')

    expect(createTransfer).toHaveBeenCalledTimes(2)
    expect(createTransfer).toHaveBeenNthCalledWith(1, expect.objectContaining({ idempotencyKey: key, amount: '25.00' }))
    expect(createTransfer).toHaveBeenNthCalledWith(2, expect.objectContaining({ idempotencyKey: key, amount: '25.00' }))
  })
})
