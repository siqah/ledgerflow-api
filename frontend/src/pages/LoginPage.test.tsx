import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { login } from '../api/client'
import { AuthProvider } from '../auth/AuthProvider'
import { LoginPage } from './LoginPage'

vi.mock('../api/client', () => ({
  login: vi.fn(),
  register: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
}))

function renderLogin() {
  const client = new QueryClient()
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/login']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <AuthProvider>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/" element={<h1>Wallet home</h1>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('LoginPage', () => {
  beforeEach(() => {
    vi.mocked(login).mockReset()
  })

  it('validates the email before calling the API', async () => {
    const user = userEvent.setup()
    renderLogin()
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Enter a valid email address.')
    expect(login).not.toHaveBeenCalled()
  })

  it('signs in and leaves the login screen', async () => {
    vi.mocked(login).mockResolvedValue({
      accessToken: 'token',
      tokenType: 'Bearer',
      userId: 'user-1',
      email: 'ada@example.com',
    })
    const user = userEvent.setup()
    renderLogin()
    await user.type(screen.getByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText('Password'), 'Password123!')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('heading', { name: 'Wallet home' })).toBeInTheDocument()
    expect(login).toHaveBeenCalledWith('ada@example.com', 'Password123!')
  })

  it('shows the API error for invalid credentials', async () => {
    vi.mocked(login).mockRejectedValue(new Error('Invalid email or password.'))
    const user = userEvent.setup()
    renderLogin()
    await user.type(screen.getByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText('Password'), 'wrong-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password.')
  })
})
