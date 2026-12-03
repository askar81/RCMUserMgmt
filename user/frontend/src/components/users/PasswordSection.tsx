import { AlertCircle, Eye, EyeOff, KeyRound, Loader2, LockKeyhole } from 'lucide-react'
import { useId, useState, type FormEvent } from 'react'
import { useApp } from '../../context/AppContext'
import { useToast } from '../../context/ToastContext'
import { P } from '../../data/permissions'
import { cn, formatRelative, fullName } from '../../lib/format'
import type { User } from '../../types'

const MIN_LENGTH = 12
/** BCrypt only uses the first 72 bytes; the server rejects longer passwords. */
const MAX_BYTES = 72

type Errors = { password?: string; confirm?: string }

function validate(password: string, confirm: string, username: string): Errors {
  const errors: Errors = {}
  if (!password) errors.password = 'Enter a password.'
  else if ([...password].length < MIN_LENGTH) errors.password = `Use at least ${MIN_LENGTH} characters.`
  else if (new TextEncoder().encode(password).length > MAX_BYTES) errors.password = 'The password is too long (72 bytes at most).'
  else if (!password.trim()) errors.password = "The password can't be only spaces."
  else if (username.length >= 3 && password.toLowerCase().includes(username.toLowerCase())) errors.password = 'The password must not contain the username.'
  if (!errors.password && confirm !== password) errors.confirm = 'The passwords do not match.'
  return errors
}

/** Sets or changes a user's password. Saved separately from the profile; the server stores only a hash. */
export function PasswordSection({ user }: { user: User }) {
  const { can, setUserPassword } = useApp()
  const toast = useToast()
  const id = useId()
  const [open, setOpen] = useState(false)
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [reveal, setReveal] = useState(false)
  const [submitted, setSubmitted] = useState(false)
  const [serverError, setServerError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  const canEdit = can(P.USERS_EDIT)
  const errors = submitted ? validate(password, confirm, user.username) : {}

  const close = () => {
    setOpen(false)
    setPassword('')
    setConfirm('')
    setReveal(false)
    setSubmitted(false)
    setServerError(null)
  }

  const save = async (e: FormEvent) => {
    e.preventDefault()
    setSubmitted(true)
    setServerError(null)
    if (Object.keys(validate(password, confirm, user.username)).length > 0) return
    setSaving(true)
    const result = await setUserPassword(user.id, password)
    setSaving(false)
    if (!result.ok) {
      setServerError(result.fieldErrors.password ?? result.error)
      return
    }
    toast.success(user.hasPassword ? 'Password changed' : 'Password set', `${fullName(user)} can sign in with the new password.`)
    close()
  }

  return (
    <section className="mt-6 rounded-xl border border-slate-200 bg-slate-50/60 p-5" aria-labelledby={`${id}-title`}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-white ring-1 ring-slate-200">
            <LockKeyhole className="h-4.5 w-4.5 text-slate-600" aria-hidden />
          </span>
          <div>
            <h3 id={`${id}-title`} className="text-sm font-semibold text-slate-900">Password</h3>
            <p className="text-xs text-slate-500">
              {user.hasPassword
                ? `Set${user.passwordChangedAt ? ` · last changed ${formatRelative(user.passwordChangedAt)}` : ''}. Stored as a one-way hash.`
                : 'No password set. This user cannot sign in with a password yet.'}
            </p>
          </div>
        </div>
        {!open && (
          <button
            type="button"
            className="btn-secondary"
            onClick={() => setOpen(true)}
            disabled={!canEdit}
            title={canEdit ? undefined : 'Requires Edit Users permission'}
          >
            <KeyRound className="h-4 w-4" /> {user.hasPassword ? 'Change password' : 'Set password'}
          </button>
        )}
      </div>

      {open && (
        // A separate form so Enter here never submits the profile form.
        <form onSubmit={save} noValidate className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2">
          <PasswordInput
            label="New password"
            name="new-password"
            value={password}
            onChange={setPassword}
            reveal={reveal}
            error={errors.password}
            hint={`At least ${MIN_LENGTH} characters. A passphrase of a few words works well.`}
            autoFocus
          />
          <PasswordInput
            label="Confirm password"
            name="confirm-password"
            value={confirm}
            onChange={setConfirm}
            reveal={reveal}
            error={errors.confirm}
          />

          <div className="sm:col-span-2">
            <button
              type="button"
              onClick={() => setReveal((r) => !r)}
              className="inline-flex items-center gap-1.5 rounded px-1 text-sm font-medium text-sky-700 hover:text-sky-900"
              aria-pressed={reveal}
            >
              {reveal ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              {reveal ? 'Hide passwords' : 'Show passwords'}
            </button>
          </div>

          {serverError && (
            <p role="alert" className="flex items-center gap-1.5 text-sm text-red-700 sm:col-span-2">
              <AlertCircle className="h-4 w-4 shrink-0" /> {serverError}
            </p>
          )}

          <div className="flex justify-end gap-3 sm:col-span-2">
            <button type="button" className="btn-secondary" onClick={close} disabled={saving}>
              Cancel
            </button>
            <button type="submit" className="btn-primary" disabled={saving}>
              {saving ? <Loader2 className="h-4 w-4 animate-spin" /> : <KeyRound className="h-4 w-4" />}
              {saving ? 'Saving…' : 'Save password'}
            </button>
          </div>
        </form>
      )}
    </section>
  )
}

interface PasswordInputProps {
  label: string
  name: string
  value: string
  onChange: (v: string) => void
  reveal: boolean
  error?: string
  hint?: string
  autoFocus?: boolean
}

function PasswordInput({ label, name, value, onChange, reveal, error, hint, autoFocus }: PasswordInputProps) {
  const id = useId()
  const msgId = `${id}-msg`
  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-sm font-medium text-slate-700">
        {label}
      </label>
      <input
        id={id}
        name={name}
        type={reveal ? 'text' : 'password'}
        autoComplete="new-password"
        spellCheck={false}
        autoFocus={autoFocus}
        aria-invalid={!!error}
        aria-describedby={error || hint ? msgId : undefined}
        className={cn('input', error && 'input-error')}
        value={value}
        onChange={(e) => onChange(e.target.value)}
      />
      {error ? (
        <p id={msgId} className="mt-1.5 flex items-center gap-1 text-xs text-red-600">
          <AlertCircle className="h-3.5 w-3.5 shrink-0" aria-hidden />
          {error}
        </p>
      ) : (
        hint && <p id={msgId} className="mt-1.5 text-xs text-slate-500">{hint}</p>
      )}
    </div>
  )
}
