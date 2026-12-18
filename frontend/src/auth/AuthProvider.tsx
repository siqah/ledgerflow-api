import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { login as apiLogin, register as apiRegister, setUnauthorizedHandler } from '../api/client'
import { clearSession, readSession, writeSession, type Session } from './storage'

type AuthContextValue = {
  user: Session | null
  login: (email: string, password: string) => Promise<void>
  register: (email: string, password: string) => Promise<void>
  logout: () => void
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<Session | null>(() => readSession())

  useEffect(() => {
    setUnauthorizedHandler(() => {
      clearSession()
      setUser(null)
    })
  }, [])

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      async login(email, password) {
        const response = await apiLogin(email, password)
        const session = { token: response.accessToken, email: response.email }
        writeSession(session)
        setUser(session)
      },
      async register(email, password) {
        const response = await apiRegister(email, password)
        const session = { token: response.accessToken, email: response.email }
        writeSession(session)
        setUser(session)
      },
      logout() {
        clearSession()
        setUser(null)
      },
    }),
    [user],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth must be used within AuthProvider')
  }
  return context
}
