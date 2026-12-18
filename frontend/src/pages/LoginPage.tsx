import { useState, type FormEvent } from 'react'
import { Navigate, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthProvider'
import { AuthLayout } from '../components/AuthLayout'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export function LoginPage() {
  const { user, login } = useAuth()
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
    if (!password) {
      setError('Enter your password.')
      return
    }
    setPending(true)
    setError(null)
    try {
      await login(email.trim(), password)
      navigate('/')
    } catch (caught) {
      setError(caught instanceof Error ? caught.message : 'Login failed.')
    } finally {
      setPending(false)
    }
  }

  return (
    <AuthLayout
      title="Sign in"
      subtitle="Use the wallet you registered. A bad password stays on this screen."
      alternate={{ href: '/register', prompt: 'New here?', label: 'Create a wallet' }}
    >
      <form className="space-y-4" onSubmit={onSubmit} noValidate>
        <Field label="Email" type="email" value={email} autoComplete="email" onChange={setEmail} />
        <Field label="Password" type="password" value={password} autoComplete="current-password" onChange={setPassword} />
        {error && (
          <p role="alert" className="rounded-md border border-copper/30 bg-copper/5 px-3 py-2 text-sm text-copper">
            {error}
          </p>
        )}
        <button
          type="submit"
          disabled={pending}
          className="w-full rounded-md bg-forest px-4 py-2.5 text-sm font-medium text-white transition hover:bg-forest-dark disabled:opacity-60"
        >
          {pending ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
    </AuthLayout>
  )
}

export function Field({
  label,
  value,
  onChange,
  type = 'text',
  autoComplete,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  type?: string
  autoComplete?: string
}) {
  return (
    <label className="block text-sm font-medium text-ink">
      {label}
      <input
        type={type}
        value={value}
        autoComplete={autoComplete}
        onChange={(event) => onChange(event.target.value)}
        className="mt-1.5 w-full rounded-md border border-line bg-card px-3 py-2 text-base font-normal outline-none ring-forest/30 focus:ring-2"
      />
    </label>
  )
}
