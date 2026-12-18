const TOKEN_KEY = 'ledgerflow.token'
const EMAIL_KEY = 'ledgerflow.email'

export type Session = {
  token: string
  email: string
}

export function readSession(): Session | null {
  const token = localStorage.getItem(TOKEN_KEY)
  const email = localStorage.getItem(EMAIL_KEY)
  if (!token || !email) {
    return null
  }
  return { token, email }
}

export function writeSession(session: Session) {
  localStorage.setItem(TOKEN_KEY, session.token)
  localStorage.setItem(EMAIL_KEY, session.email)
}

export function clearSession() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(EMAIL_KEY)
}
