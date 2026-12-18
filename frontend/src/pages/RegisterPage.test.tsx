import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { register } from '../api/client'
import { AuthProvider } from '../auth/AuthProvider'
import { RegisterPage } from './RegisterPage'

vi.mock('../api/client', () => ({
  login: vi.fn(),
  register: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
}))

function renderRegister() {
  return render(
    <MemoryRouter initialEntries={['/register']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AuthProvider>
        <Routes>
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/" element={<h1>Wallet home</h1>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('RegisterPage', () => {
  beforeEach(() => {
    vi.mocked(register).mockReset()
  })

  it('requires a password of at least 8 characters', async () => {
    const user = userEvent.setup()
    renderRegister()
    await user.type(screen.getByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText('Password'), 'short')
    await user.click(screen.getByRole('button', { name: 'Create wallet' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Password must be at least 8 characters.')
    expect(register).not.toHaveBeenCalled()
  })

  it('registers and opens the wallet', async () => {
    vi.mocked(register).mockResolvedValue({
      accessToken: 'token',
      tokenType: 'Bearer',
      userId: 'user-1',
      email: 'ada@example.com',
    })
    const user = userEvent.setup()
    renderRegister()
    await user.type(screen.getByLabelText('Email'), 'ada@example.com')
    await user.type(screen.getByLabelText('Password'), 'Password123!')
    await user.click(screen.getByRole('button', { name: 'Create wallet' }))
    expect(await screen.findByRole('heading', { name: 'Wallet home' })).toBeInTheDocument()
  })
})
