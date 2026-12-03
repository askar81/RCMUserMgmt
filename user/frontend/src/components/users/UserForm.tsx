import { AlertCircle, Loader2, Save, UserPlus } from 'lucide-react'
import { useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { useApp, type Result } from '../../context/AppContext'
import { P } from '../../data/permissions'
import { cn } from '../../lib/format'
import { normalizeUserInput, validateUser, type FormErrors } from '../../lib/validation'
import type { User, UserInput } from '../../types'
import { ClientAccessField } from './ClientAccessField'
import { PermissionPreview } from './PermissionPreview'

const EMPTY: UserInput = { username: '', firstName: '', lastName: '', email: '', employeeId: '', department: '', roleId: '', allClients: false, clientCodes: [] }

const FIELD_ORDER: (keyof UserInput)[] = ['username', 'firstName', 'lastName', 'email', 'employeeId', 'department', 'roleId', 'clientCodes']

interface UserFormProps {
  /** When provided, the form edits this user instead of creating a new one. */
  user?: User
  /** Called with the normalized input after a successful submit. */
  onSaved: (input: UserInput) => void
  onCancel?: () => void
  /** Persists the input; a failed result's message and field errors are shown in the form. */
  onSubmit: (input: UserInput) => Promise<Result>
}

export function UserForm({ user, onSaved, onCancel, onSubmit }: UserFormProps) {
  const { users, roles, departments, getRole, can } = useApp()
  const isEdit = !!user
  // Creating a user requires users.create; changing an existing user's role or client access also requires roles.manage.
  const roleLocked = isEdit && !can(P.ROLES_MANAGE)

  const initial: UserInput = user
    ? { username: user.username, firstName: user.firstName, lastName: user.lastName, email: user.email, employeeId: user.employeeId, department: user.department, roleId: user.roleId, allClients: user.allClients, clientCodes: user.clientCodes }
    : EMPTY

  const [values, setValues] = useState<UserInput>(initial)
  const [errors, setErrors] = useState<FormErrors>({})
  const [touched, setTouched] = useState<Partial<Record<keyof UserInput, boolean>>>({})
  const [submitted, setSubmitted] = useState(false)
  const [saving, setSaving] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const formRef = useRef<HTMLFormElement>(null)

  const revalidate = (next: UserInput) => setErrors(validateUser(next, users, user?.id))

  const set = (field: keyof UserInput, value: string) => {
    const next = { ...values, [field]: value }
    setValues(next)
    setFormError(null)
    if (touched[field] || submitted) revalidate(next)
  }

  const setClients = (allClients: boolean, clientCodes: string[]) => {
    const next = { ...values, allClients, clientCodes }
    setValues(next)
    setFormError(null)
    setTouched((t) => ({ ...t, clientCodes: true }))
    revalidate(next)
  }

  const blur = (field: keyof UserInput) => {
    setTouched((t) => ({ ...t, [field]: true }))
    revalidate(values)
  }

  const visibleError = (field: keyof UserInput) => (touched[field] || submitted ? errors[field] : undefined)

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSubmitted(true)
    const found = validateUser(values, users, user?.id)
    setErrors(found)
    const firstInvalid = FIELD_ORDER.find((f) => found[f])
    if (firstInvalid) {
      formRef.current?.querySelector<HTMLElement>(`[name="${firstInvalid}"]`)?.focus()
      return
    }

    setSaving(true)
    const normalized = normalizeUserInput(values)
    const result = await onSubmit(normalized)
    setSaving(false)
    if (!result.ok) {
      // Field errors come back from server-side validation (e.g. a username taken since the page loaded).
      const serverErrors = result.fieldErrors as FormErrors
      if (Object.keys(serverErrors).length > 0) setErrors(serverErrors)
      else setFormError(result.error)
      return
    }
    onSaved(normalized)
    if (!isEdit) {
      setValues(EMPTY)
      setErrors({})
      setTouched({})
      setSubmitted(false)
    }
  }

  const errorCount = Object.keys(errors).length
  const selectedRole = getRole(values.roleId)

  return (
    <div className={cn('grid grid-cols-1 gap-6', 'lg:grid-cols-5')}>
      <form ref={formRef} onSubmit={handleSubmit} noValidate className={cn('lg:col-span-3', !isEdit && 'card p-6')}>
        {submitted && errorCount > 0 && (
          <div role="alert" className="mb-5 flex gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
            <p>
              Please fix {errorCount} {errorCount === 1 ? 'field' : 'fields'} before {isEdit ? 'saving' : 'creating this user'}.
            </p>
          </div>
        )}
        {formError && (
          <div role="alert" className="mb-5 flex gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
            <p>{formError}</p>
          </div>
        )}

        <fieldset disabled={saving} className="grid grid-cols-1 gap-x-4 gap-y-5 sm:grid-cols-2">
          <legend className="sr-only">User details</legend>
          <Field
            label="Username"
            error={visibleError('username')}
            hint="Used to sign in to RCM applications (e.g. RCM Charge)"
            required
            className="sm:col-span-2"
          >
            {(id, describedBy) => (
              <input id={id} name="username" autoComplete="username" spellCheck={false} aria-describedby={describedBy} aria-invalid={!!visibleError('username')}
                className={cn('input font-mono lowercase', visibleError('username') && 'input-error')} value={values.username}
                onChange={(e) => set('username', e.target.value)} onBlur={() => blur('username')} placeholder="jdoe" />
            )}
          </Field>
          <Field label="First name" error={visibleError('firstName')} required>
            {(id, describedBy) => (
              <input id={id} name="firstName" autoComplete="given-name" aria-describedby={describedBy} aria-invalid={!!visibleError('firstName')}
                className={cn('input', visibleError('firstName') && 'input-error')} value={values.firstName}
                onChange={(e) => set('firstName', e.target.value)} onBlur={() => blur('firstName')} placeholder="Jane" />
            )}
          </Field>
          <Field label="Last name" error={visibleError('lastName')} required>
            {(id, describedBy) => (
              <input id={id} name="lastName" autoComplete="family-name" aria-describedby={describedBy} aria-invalid={!!visibleError('lastName')}
                className={cn('input', visibleError('lastName') && 'input-error')} value={values.lastName}
                onChange={(e) => set('lastName', e.target.value)} onBlur={() => blur('lastName')} placeholder="Doe" />
            )}
          </Field>
          <Field label="Work email" error={visibleError('email')} required className="sm:col-span-2">
            {(id, describedBy) => (
              <input id={id} name="email" type="email" autoComplete="email" aria-describedby={describedBy} aria-invalid={!!visibleError('email')}
                className={cn('input', visibleError('email') && 'input-error')} value={values.email}
                onChange={(e) => set('email', e.target.value)} onBlur={() => blur('email')} placeholder="jane.doe@rcmhealth.com" />
            )}
          </Field>
          <Field label="Employee ID" error={visibleError('employeeId')} hint="Format: EMP-1234" required>
            {(id, describedBy) => (
              <input id={id} name="employeeId" aria-describedby={describedBy} aria-invalid={!!visibleError('employeeId')}
                className={cn('input font-mono uppercase', visibleError('employeeId') && 'input-error')} value={values.employeeId}
                onChange={(e) => set('employeeId', e.target.value)} onBlur={() => blur('employeeId')} placeholder="EMP-1234" />
            )}
          </Field>
          <Field label="Department" error={visibleError('department')} required>
            {(id, describedBy) => (
              <select id={id} name="department" aria-describedby={describedBy} aria-invalid={!!visibleError('department')}
                className={cn('input', visibleError('department') && 'input-error', !values.department && 'text-slate-400')} value={values.department}
                onChange={(e) => set('department', e.target.value)} onBlur={() => blur('department')}>
                <option value="" disabled>Select department…</option>
                {departments.map((d) => (
                  <option key={d} value={d} className="text-slate-900">{d}</option>
                ))}
              </select>
            )}
          </Field>
          <Field
            label="Role"
            error={visibleError('roleId')}
            hint={roleLocked ? 'Changing roles requires the Assign Roles & Permissions permission' : 'Determines what this user can access'}
            required
            className="sm:col-span-2"
          >
            {(id, describedBy) => (
              <select id={id} name="roleId" aria-describedby={describedBy} aria-invalid={!!visibleError('roleId')}
                disabled={roleLocked}
                className={cn('input disabled:bg-slate-50 disabled:text-slate-500', visibleError('roleId') && 'input-error', !values.roleId && 'text-slate-400')} value={values.roleId}
                onChange={(e) => set('roleId', e.target.value)} onBlur={() => blur('roleId')}>
                <option value="" disabled>Select role…</option>
                {roles.map((r) => (
                  <option key={r.id} value={r.id} className="text-slate-900">
                    {r.name} — {r.permissions.length} permissions
                  </option>
                ))}
              </select>
            )}
          </Field>
          <ClientAccessField
            allClients={values.allClients}
            clientCodes={values.clientCodes}
            onChange={setClients}
            error={visibleError('clientCodes')}
            disabled={roleLocked}
            disabledReason="Changing client access requires the Assign Roles & Permissions permission."
          />
        </fieldset>

        <div className="mt-6 flex flex-col-reverse gap-3 border-t border-slate-200 pt-5 sm:flex-row sm:justify-end">
          {onCancel && (
            <button type="button" onClick={onCancel} className="btn-secondary" disabled={saving}>
              Cancel
            </button>
          )}
          <button type="submit" className="btn-primary" disabled={saving}>
            {saving ? <Loader2 className="h-4 w-4 animate-spin" /> : isEdit ? <Save className="h-4 w-4" /> : <UserPlus className="h-4 w-4" />}
            {saving ? 'Saving…' : isEdit ? 'Save changes' : 'Create user'}
          </button>
        </div>
      </form>

      <aside className="lg:col-span-2" aria-label="Permission preview">
        <h3 className="mb-2 text-sm font-semibold text-slate-900">Permission preview</h3>
        <PermissionPreview role={selectedRole} />
      </aside>
    </div>
  )
}

interface FieldProps {
  label: string
  error?: string
  hint?: string
  required?: boolean
  className?: string
  children: (id: string, describedBy: string | undefined) => ReactNode
}

function Field({ label, error, hint, required, className, children }: FieldProps) {
  const id = useId()
  const msgId = `${id}-msg`
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1.5 block text-sm font-medium text-slate-700">
        {label}
        {required && <span className="ml-0.5 text-red-600" aria-hidden>*</span>}
      </label>
      {children(id, error || hint ? msgId : undefined)}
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
