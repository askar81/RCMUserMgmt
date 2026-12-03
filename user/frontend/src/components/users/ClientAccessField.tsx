import { AlertCircle, AlertTriangle, Building2, Check, Globe2, Loader2, Plus, X } from 'lucide-react'
import { useId, useState } from 'react'
import { useApp } from '../../context/AppContext'
import { cn } from '../../lib/format'

interface ClientAccessFieldProps {
  allClients: boolean
  clientCodes: string[]
  onChange: (allClients: boolean, clientCodes: string[]) => void
  error?: string
  disabled?: boolean
  disabledReason?: string
}

/** Chooses between "All clients" and a specific set of RCM Charge clients. */
export function ClientAccessField({ allClients, clientCodes, onChange, error, disabled, disabledReason }: ClientAccessFieldProps) {
  const { clientDirectory } = useApp()
  const groupId = useId()
  const errorId = `${groupId}-error`

  const toggleCode = (code: string) =>
    onChange(false, clientCodes.includes(code) ? clientCodes.filter((c) => c !== code) : [...clientCodes, code].sort())

  const known = clientDirectory?.clients ?? []
  // Codes granted earlier that Charge no longer lists (or can't be checked during an outage) stay visible and removable.
  const orphaned = clientCodes.filter((c) => !known.some((k) => k.clientCode === c))

  return (
    <fieldset disabled={disabled} aria-describedby={error ? errorId : undefined} className="sm:col-span-2">
      <legend className="mb-1.5 block text-sm font-medium text-slate-700">
        Client access<span className="ml-0.5 text-red-600" aria-hidden>*</span>
      </legend>
      {disabled && disabledReason && <p className="mb-2 text-xs text-slate-500">{disabledReason}</p>}

      <div className="grid grid-cols-1 gap-2 sm:grid-cols-2" role="radiogroup" aria-label="Client access scope">
        <ScopeOption
          name={groupId}
          checked={allClients}
          onSelect={() => onChange(true, [])}
          icon={Globe2}
          title="All clients"
          description="Every client's records, including clients added later."
        />
        <ScopeOption
          name={groupId}
          checked={!allClients}
          onSelect={() => onChange(false, clientCodes)}
          icon={Building2}
          title="Selected clients"
          description="Only the clients checked below."
        />
      </div>

      {!allClients && (
        <div className={cn('mt-3 rounded-lg border bg-white', error ? 'border-red-300' : 'border-slate-200')}>
          {clientDirectory === null ? (
            <p className="flex items-center gap-2 px-4 py-3 text-sm text-slate-500">
              <Loader2 className="h-4 w-4 animate-spin" /> Loading clients from RCM Charge…
            </p>
          ) : (
            <>
              {!clientDirectory.available && (
                <div className="flex gap-2 border-b border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
                  <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden />
                  <p>
                    {clientDirectory.message ?? 'The client list is unavailable.'} You can still enter client codes; they'll be
                    matched when RCM Charge is back.
                  </p>
                </div>
              )}
              <ul className="max-h-56 divide-y divide-slate-100 overflow-y-auto">
                {known.map((c) => {
                  const checked = clientCodes.includes(c.clientCode)
                  return (
                    <li key={c.clientCode}>
                      <label className="relative flex cursor-pointer items-center gap-3 px-4 py-2.5 hover:bg-slate-50">
                        <input type="checkbox" className="peer sr-only" checked={checked} onChange={() => toggleCode(c.clientCode)} />
                        <CheckMark checked={checked} />
                        <span className="min-w-0 flex-1">
                          <span className="block truncate text-sm font-medium text-slate-800">{c.name}</span>
                          <span className="font-mono text-xs text-slate-500">{c.clientCode}</span>
                        </span>
                        {!c.active && <span className="rounded bg-slate-100 px-1.5 py-0.5 text-[11px] font-medium text-slate-600">Inactive</span>}
                      </label>
                    </li>
                  )
                })}
                {orphaned.map((code) => (
                  <li key={code} className="flex items-center gap-3 px-4 py-2.5">
                    <CheckMark checked />
                    <span className="min-w-0 flex-1">
                      <span className="block font-mono text-sm font-medium text-slate-800">{code}</span>
                      <span className="text-xs text-slate-500">
                        {clientDirectory.available ? 'Not found in RCM Charge' : 'Not verified'}
                      </span>
                    </span>
                    <button type="button" onClick={() => toggleCode(code)} className="rounded p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700" aria-label={`Remove ${code}`}>
                      <X className="h-4 w-4" />
                    </button>
                  </li>
                ))}
                {known.length === 0 && orphaned.length === 0 && clientDirectory.available && (
                  <li className="px-4 py-3 text-sm text-slate-500">RCM Charge has no clients yet.</li>
                )}
              </ul>
              {!clientDirectory.available && <ManualCodeEntry existing={clientCodes} onAdd={(code) => onChange(false, [...clientCodes, code].sort())} />}
            </>
          )}
        </div>
      )}

      {error && (
        <p id={errorId} className="mt-1.5 flex items-center gap-1 text-xs text-red-600">
          <AlertCircle className="h-3.5 w-3.5 shrink-0" aria-hidden />
          {error}
        </p>
      )}
    </fieldset>
  )
}

interface ScopeOptionProps {
  name: string
  checked: boolean
  onSelect: () => void
  icon: typeof Globe2
  title: string
  description: string
}

function ScopeOption({ name, checked, onSelect, icon: Icon, title, description }: ScopeOptionProps) {
  return (
    <label
      className={cn(
        'relative flex cursor-pointer gap-3 rounded-lg border p-3 transition-colors has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-sky-500',
        checked ? 'border-sky-600 bg-sky-50/60' : 'border-slate-200 bg-white hover:border-slate-300',
      )}
    >
      <input type="radio" name={name} className="sr-only" checked={checked} onChange={onSelect} />
      <Icon className={cn('mt-0.5 h-4.5 w-4.5 shrink-0', checked ? 'text-sky-700' : 'text-slate-400')} aria-hidden />
      <span>
        <span className="block text-sm font-medium text-slate-900">{title}</span>
        <span className="block text-xs text-slate-500">{description}</span>
      </span>
    </label>
  )
}

function CheckMark({ checked }: { checked: boolean }) {
  return (
    <span
      aria-hidden
      className={cn(
        'flex h-4.5 w-4.5 shrink-0 items-center justify-center rounded border peer-focus-visible:ring-2 peer-focus-visible:ring-sky-500',
        checked ? 'border-sky-700 bg-sky-700 text-white' : 'border-slate-300 bg-white',
      )}
    >
      {checked && <Check className="h-3 w-3" strokeWidth={3} />}
    </span>
  )
}

function ManualCodeEntry({ existing, onAdd }: { existing: string[]; onAdd: (code: string) => void }) {
  const [code, setCode] = useState('')
  const normalized = code.trim().toUpperCase()
  const add = () => {
    if (normalized && !existing.includes(normalized)) onAdd(normalized)
    setCode('')
  }
  return (
    <div className="flex gap-2 border-t border-slate-100 p-3">
      <input
        className="input font-mono uppercase"
        value={code}
        onChange={(e) => setCode(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter') {
            e.preventDefault()
            add()
          }
        }}
        placeholder="Client code, e.g. DEMO"
        aria-label="Client code"
      />
      <button type="button" className="btn-secondary px-3" onClick={add} disabled={!normalized}>
        <Plus className="h-4 w-4" /> Add
      </button>
    </div>
  )
}
