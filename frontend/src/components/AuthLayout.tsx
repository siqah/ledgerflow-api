import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'

export function AuthLayout({
  title,
  subtitle,
  alternate,
  children,
}: {
  title: string
  subtitle: string
  alternate: { href: string; prompt: string; label: string }
  children: ReactNode
}) {
  return (
    <div className="grid min-h-screen lg:grid-cols-[1.1fr_0.9fr]">
      <section className="hidden flex-col justify-between bg-ink px-12 py-12 text-paper lg:flex">
        <div className="font-serif text-3xl italic tracking-tight">LedgerFlow</div>
        <div className="max-w-md">
          <p className="font-serif text-5xl leading-[1.05] tracking-tight">A wallet whose balance you can recompute.</p>
          <p className="mt-6 text-base leading-7 text-paper/75">
            Every transfer is locked, idempotent, and written twice. The dashboard checks the stored balance against
            the immutable ledger while you watch.
          </p>
        </div>
        <p className="font-mono text-xs uppercase tracking-[0.18em] text-paper/50">Double-entry · Java 21 · PostgreSQL</p>
      </section>
      <section className="flex items-center justify-center px-6 py-12">
        <div className="w-full max-w-md">
          <p className="font-serif text-2xl italic lg:hidden">LedgerFlow</p>
          <h1 className="mt-6 font-serif text-4xl tracking-tight text-ink">{title}</h1>
          <p className="mt-2 text-sm leading-6 text-ink/70">{subtitle}</p>
          <div className="mt-8">{children}</div>
          <p className="mt-6 text-sm text-ink/70">
            {alternate.prompt}{' '}
            <Link className="font-medium text-forest underline-offset-4 hover:underline" to={alternate.href}>
              {alternate.label}
            </Link>
          </p>
        </div>
      </section>
    </div>
  )
}
