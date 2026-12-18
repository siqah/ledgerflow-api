import { useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { createTransfer } from '../api/client'
import { AMOUNT_PATTERN, UUID_PATTERN, createIdempotencyKey } from '../lib/format'

type Notice = { kind: 'sent' | 'replayed'; transferId: string }

type Submission = {
  receiverWalletId: string
  amount: string
  description: string
  idempotencyKey: string
}

export function TransferForm() {
  const queryClient = useQueryClient()
  const [receiverWalletId, setReceiverWalletId] = useState('')
  const [amount, setAmount] = useState('')
  const [description, setDescription] = useState('')
  const [idempotencyKey, setIdempotencyKey] = useState(createIdempotencyKey)
  const [lastSubmission, setLastSubmission] = useState<Submission | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<Notice | null>(null)

  const mutation = useMutation({
    mutationFn: (input: Submission) => createTransfer(input),
    onSuccess: async (result, variables) => {
      setLastSubmission(variables)
      setNotice({ kind: result.replayed ? 'replayed' : 'sent', transferId: result.transfer.transferId })
      setError(null)
      await queryClient.invalidateQueries({ queryKey: ['wallet'] })
      await queryClient.invalidateQueries({ queryKey: ['reconcile'] })
      await queryClient.invalidateQueries({ queryKey: ['transactions'] })
    },
    onError: (caught) => {
      setNotice(null)
      setError(caught instanceof Error ? caught.message : 'Transfer failed.')
    },
  })

  function validate(submission: Submission) {
    if (!UUID_PATTERN.test(submission.receiverWalletId.trim())) {
      return 'Receiver wallet ID must be a UUID.'
    }
    if (!AMOUNT_PATTERN.test(submission.amount) || Number(submission.amount) <= 0) {
      return 'Enter an amount greater than zero, with at most 4 decimal places.'
    }
    if (submission.description.trim().length > 255) {
      return 'Reference must be 255 characters or fewer.'
    }
    return null
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    const submission = { receiverWalletId, amount: amount.trim(), description, idempotencyKey }
    const validationError = validate(submission)
    if (validationError) {
      setError(validationError)
      setNotice(null)
      return
    }
    mutation.mutate(submission)
  }

  function replay() {
    if (!lastSubmission) {
      return
    }
    mutation.mutate(lastSubmission)
  }

  return (
    <section className="rounded-2xl border border-line bg-card p-5 shadow-card">
      <div className="flex items-baseline justify-between gap-3">
        <h2 className="font-serif text-2xl tracking-tight">Send transfer</h2>
        <button
          type="button"
          className="text-xs font-medium text-forest underline-offset-4 hover:underline"
          onClick={() => {
            setIdempotencyKey(createIdempotencyKey())
            setNotice(null)
          }}
        >
          New idempotency key
        </button>
      </div>
      <p className="mt-1 text-xs leading-5 text-ink/60">
        Send retries the current form. Replay resubmits the last payload with the same key, so the ledger is not charged twice.
        Change the amount and send again to see a 409 conflict.
      </p>
      <form className="mt-4 space-y-3" onSubmit={onSubmit} noValidate>
        <label className="block text-sm font-medium">
          Receiver wallet ID
          <input
            value={receiverWalletId}
            onChange={(event) => setReceiverWalletId(event.target.value)}
            placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
            className="mt-1.5 w-full rounded-md border border-line bg-paper/40 px-3 py-2 font-mono text-xs outline-none ring-forest/30 focus:ring-2"
          />
        </label>
        <div className="grid grid-cols-2 gap-3">
          <label className="block text-sm font-medium">
            Amount
            <input
              inputMode="decimal"
              value={amount}
              onChange={(event) => setAmount(event.target.value)}
              placeholder="25.00"
              className="mt-1.5 w-full rounded-md border border-line bg-paper/40 px-3 py-2 font-mono text-sm outline-none ring-forest/30 focus:ring-2"
            />
          </label>
          <label className="block text-sm font-medium">
            Reference
            <input
              value={description}
              onChange={(event) => setDescription(event.target.value)}
              placeholder="Lunch"
              className="mt-1.5 w-full rounded-md border border-line bg-paper/40 px-3 py-2 text-sm outline-none ring-forest/30 focus:ring-2"
            />
          </label>
        </div>
        <div className="rounded-lg border border-dashed border-line px-3 py-2">
          <p className="text-[11px] uppercase tracking-[0.14em] text-ink/45">Idempotency-Key</p>
          <p data-testid="idempotency-key" className="mt-1 break-all font-mono text-xs">
            {idempotencyKey}
          </p>
        </div>
        {error && (
          <p role="alert" className="rounded-md border border-copper/30 bg-copper/5 px-3 py-2 text-sm text-copper">
            {error}
          </p>
        )}
        {notice && (
          <p role="status" className="rounded-md border border-forest/20 bg-forest/5 px-3 py-2 text-sm text-forest-dark">
            {notice.kind === 'replayed'
              ? `Idempotent replay accepted. Original transfer ${notice.transferId} was returned and the balance was not debited again.`
              : `Transfer ${notice.transferId} completed.`}
          </p>
        )}
        <div className="flex flex-col gap-2 sm:flex-row">
          <button
            type="submit"
            disabled={mutation.isPending}
            className="rounded-md bg-forest px-4 py-2.5 text-sm font-medium text-white hover:bg-forest-dark disabled:opacity-60"
          >
            {mutation.isPending ? 'Sending…' : 'Send transfer'}
          </button>
          <button
            type="button"
            onClick={replay}
            disabled={!lastSubmission || mutation.isPending}
            className="rounded-md border border-ink/15 px-4 py-2.5 text-sm font-medium hover:bg-paper disabled:opacity-50"
          >
            Replay last request
          </button>
        </div>
      </form>
    </section>
  )
}
