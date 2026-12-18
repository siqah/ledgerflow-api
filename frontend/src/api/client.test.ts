import { afterEach, describe, expect, it, vi } from 'vitest'
import { createTransfer, getWallet, login, setUnauthorizedHandler } from './client'
import { writeSession } from '../auth/storage'

afterEach(() => {
  vi.unstubAllGlobals()
  setUnauthorizedHandler(() => {})
})

describe('api client', () => {
  it('calls the unauthorized handler when a protected request returns 401', async () => {
    writeSession({ token: 'stale-token', email: 'ada@example.com' })
    const onUnauthorized = vi.fn()
    setUnauthorizedHandler(onUnauthorized)
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ title: 'Unauthorized', detail: 'Authentication is required.' }), {
          status: 401,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
      ),
    )

    await expect(getWallet()).rejects.toThrow(/Authentication is required/)
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })

  it('does not redirect when login itself is rejected', async () => {
    const onUnauthorized = vi.fn()
    setUnauthorizedHandler(onUnauthorized)
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ detail: 'Invalid email or password.' }), { status: 401 }),
      ),
    )

    await expect(login('ada@example.com', 'nope')).rejects.toThrow(/Invalid email or password/)
    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('posts a numeric amount and the idempotency key', async () => {
    writeSession({ token: 'token', email: 'ada@example.com' })
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(
        JSON.stringify({
          transferId: 'tx-1',
          senderWalletId: 'a',
          receiverWalletId: 'b',
          amount: 10.5,
          status: 'COMPLETED',
          description: 'Lunch',
          createdAt: '2026-01-01T00:00:00Z',
        }),
        { status: 201, headers: { 'X-Request-Id': 'req-1' } },
      ),
    )
    vi.stubGlobal('fetch', fetchMock)

    const result = await createTransfer({
      receiverWalletId: '11111111-1111-4111-8111-111111111111',
      amount: '10.50',
      description: 'Lunch',
      idempotencyKey: 'key-1',
    })

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    const headers = new Headers(init.headers)
    expect(headers.get('Idempotency-Key')).toBe('key-1')
    expect(headers.get('Authorization')).toBe('Bearer token')
    expect(String(init.body)).toContain('"amount":10.50')
    expect(String(init.body)).not.toContain('"amount":"10.50"')
    expect(result.replayed).toBe(false)
    expect(result.requestId).toBe('req-1')
  })
})
