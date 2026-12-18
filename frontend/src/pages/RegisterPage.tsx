import { useState, type FormEvent } from 'react'
import { Navigate, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthProvider'
import { AuthLayout } from '../components/AuthLayout'
import { Field } from './LoginPage'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function RegisterPage() {
  const { user, register } = useAuth()
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [pending, setPending] = useState(false)

  if (user) {
    return <Navigate to="/" replace />
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (!EMAIL_PATTERN.test(email.trim())) {
      setError('Enter a valid email address.')
      return
    }
    if (password.length < 8 || password.length > 72) {
      setError('Password must be at least 8 characters.')
      return
    }
    setPending(true)
    setError(null)
    try {
      await register(email.trim(), password)
      navigate('/')
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : 'Registration failed.')
    } finally {
      setPending(false)
    }
  }

  return (
    <AuthLayout
      title="Open a wallet"
      subtitle="Registration funds a sandbox balance and a matching ledger credit, so reconciliation starts balanced."
      alternate={{ href: '/login', prompt: 'Already registered?', label: 'Sign in' }}
    >
      <form className="space-y-4" onSubmit={onSubmit} noValidate>
        <Field label="Email" type="email" value={email} autoComplete="email" onChange={setEmail} />
        <Field label="Password" type="password" value={password} autoComplete="new-password" onChange={setPassword} />
        {error && (
          <p role="alert" className="rounded-md border border-copper/30 bg-copper/5 px-3 py-2 text-sm text-copper">
            {error}
          </p>
        )}
        <button
          type="submit"
          disabled={pending}
          className="w-full rounded-md bg-ink px-4 py-2.5 text-sm font-medium text-paper transition hover:bg-black disabled:opacity-60"
        >
          {pending ? 'Creating wallet…' : 'Create wallet'}
        </button>
      </form>
    </AuthLayout>
  )
}
