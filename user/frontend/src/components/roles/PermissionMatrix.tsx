import { Check, Info, Loader2, Lock, RotateCcw, Save } from 'lucide-react'
import { Fragment, useMemo, useState } from 'react'
import { useApp } from '../../context/AppContext'
import { useToast } from '../../context/ToastContext'
import { P, groupByCategory } from '../../data/permissions'
import { cn } from '../../lib/format'
import { ROLE_STYLES } from '../../lib/roleStyles'
import type { Role } from '../../types'
import { PageHeader } from '../ui/PageHeader'

/** Pending edits per role. Roles absent from the map are unchanged. */
type Draft = Record<string, string[]>

function sameSet(a: string[], b: string[]) {
  return a.length === b.length && a.every((x) => b.includes(x))
}

export function PermissionMatrix() {
  const { roles, users, permissions: catalog, can, updateRolePermissions } = useApp()
  const toast = useToast()
  const [draft, setDraft] = useState<Draft>({})
  const [saving, setSaving] = useState(false)

  const editable = can(P.ROLES_MANAGE)
  const groups = useMemo(() => groupByCategory(catalog), [catalog])

  const effective = (role: Role) => draft[role.id] ?? role.permissions
  const isGranted = (role: Role, permId: string) => effective(role).includes(permId)
  const isDirtyCell = (role: Role, permId: string) => !!draft[role.id] && draft[role.id].includes(permId) !== role.permissions.includes(permId)

  const setRolePerms = (role: Role, next: string[]) => {
    setDraft((d) => {
      const copy = { ...d }
      if (sameSet(next, role.permissions)) delete copy[role.id]
      else copy[role.id] = next
      return copy
    })
  }

  const toggle = (role: Role, permId: string) => {
    if (!editable || role.locked) return
    const current = effective(role)
    setRolePerms(role, current.includes(permId) ? current.filter((p) => p !== permId) : [...current, permId])
  }

  const toggleCategory = (role: Role, permIds: string[]) => {
    if (!editable || role.locked) return
    const current = effective(role)
    const allOn = permIds.every((p) => current.includes(p))
    setRolePerms(role, allOn ? current.filter((p) => !permIds.includes(p)) : [...new Set([...current, ...permIds])])
  }

  const pendingCells = roles.reduce((sum, role) => {
    const next = draft[role.id]
    if (!next) return sum
    return sum + catalog.filter((p) => next.includes(p.id) !== role.permissions.includes(p.id)).length
  }, 0)
  const pendingRoles = Object.keys(draft).length

  const save = async () => {
    setSaving(true)
    const result = await updateRolePermissions(draft)
    setSaving(false)
    if (!result.ok) {
      toast.error('Permissions not saved', result.error)
      return
    }
    const changed = Object.keys(draft).length
    const affected = users.filter((u) => draft[u.roleId]).length
    setDraft({})
    toast.success('Permissions updated', `${changed} ${changed === 1 ? 'role' : 'roles'} saved · ${affected} ${affected === 1 ? 'user' : 'users'} affected immediately.`)
  }

  const discard = () => {
    setDraft({})
    toast.notify('info', 'Changes discarded', 'The permission matrix was restored to its saved state.')
  }

  return (
    <>
      <PageHeader
        title="Roles & Permissions"
        description="Rows are permissions, columns are roles. Toggle a cell to grant or revoke; click a category count (e.g. 2/4) to toggle the whole group for that role."
      />

      <div className="mb-4 flex items-start gap-3 rounded-lg border border-sky-200 bg-sky-50 px-4 py-3 text-sm text-sky-900">
        <Info className="mt-0.5 h-4 w-4 shrink-0" aria-hidden />
        <p>
          The <strong>Admin User</strong> role is system-locked with full access to prevent administrator lock-out. Changes apply to every user
          assigned to a role as soon as they are saved.
        </p>
      </div>

      <div className="card overflow-hidden">
        <div className="max-h-[calc(100vh-21rem)] min-h-80 overflow-auto">
          <table className="min-w-full border-separate border-spacing-0 text-sm">
            <thead>
              <tr>
                <th scope="col" className="sticky top-0 left-0 z-30 min-w-64 border-b border-slate-200 bg-slate-50 px-4 py-3 text-left text-xs font-semibold tracking-wide text-slate-500 uppercase">
                  Permission
                </th>
                {roles.map((role) => {
                  const count = effective(role).length
                  const memberCount = users.filter((u) => u.roleId === role.id).length
                  return (
                    <th key={role.id} scope="col" className="sticky top-0 z-20 min-w-32 border-b border-l border-slate-200 bg-slate-50 px-3 py-3 text-center align-bottom">
                      <div className="flex flex-col items-center gap-1">
                        <span className={cn('h-2 w-2 rounded-full', ROLE_STYLES[role.color].dot)} aria-hidden />
                        <span className="flex items-center gap-1 text-xs font-semibold text-slate-800">
                          {role.name}
                          {role.locked && <Lock className="h-3 w-3 text-slate-400" aria-label="Locked" />}
                        </span>
                        <span className="text-[11px] font-normal text-slate-500 tabular-nums">
                          {count}/{catalog.length} · {memberCount} {memberCount === 1 ? 'user' : 'users'}
                        </span>
                        {draft[role.id] && <span className="rounded bg-amber-100 px-1.5 text-[10px] font-semibold text-amber-800 uppercase">Modified</span>}
                      </div>
                    </th>
                  )
                })}
              </tr>
            </thead>
            <tbody>
              {groups.map(({ category, permissions }) => {
                const ids = permissions.map((p) => p.id)
                return (
                  <Fragment key={category}>
                    <tr>
                      <th scope="colgroup" className="sticky left-0 z-10 border-b border-slate-200 bg-slate-100 px-4 py-2 text-left text-xs font-semibold tracking-wide text-slate-600 uppercase">
                        {category}
                      </th>
                      {roles.map((role) => {
                        const on = ids.filter((id) => isGranted(role, id)).length
                        const disabled = !editable || !!role.locked
                        return (
                          <td key={role.id} className="border-b border-l border-slate-200 bg-slate-100 px-2 py-1.5 text-center">
                            <button
                              type="button"
                              disabled={disabled}
                              onClick={() => toggleCategory(role, ids)}
                              title={disabled ? undefined : on === ids.length ? `Revoke all ${category} from ${role.name}` : `Grant all ${category} to ${role.name}`}
                              className="rounded px-2 py-0.5 text-[11px] font-medium text-slate-600 tabular-nums enabled:hover:bg-white enabled:hover:text-slate-900 disabled:cursor-default"
                            >
                              {on}/{ids.length}
                            </button>
                          </td>
                        )
                      })}
                    </tr>
                    {permissions.map((perm) => (
                      <tr key={perm.id} className="group">
                        <th scope="row" className="sticky left-0 z-10 border-b border-slate-100 bg-white px-4 py-2.5 text-left font-normal group-hover:bg-slate-50">
                          <span className="block text-sm font-medium text-slate-800">{perm.label}</span>
                          <span className="block text-xs text-slate-500">{perm.description}</span>
                        </th>
                        {roles.map((role) => {
                          const granted = isGranted(role, perm.id)
                          const dirty = isDirtyCell(role, perm.id)
                          const disabled = !editable || !!role.locked
                          return (
                            <td
                              key={role.id}
                              className={cn('border-b border-l border-slate-100 px-3 py-2.5 text-center', dirty ? 'bg-amber-50' : 'group-hover:bg-slate-50')}
                            >
                              <MatrixCheckbox
                                checked={granted}
                                disabled={disabled}
                                onChange={() => toggle(role, perm.id)}
                                label={`${perm.label} for ${role.name}`}
                              />
                            </td>
                          )
                        })}
                      </tr>
                    ))}
                  </Fragment>
                )
              })}
            </tbody>
          </table>
        </div>

        {/* Save bar */}
        <div
          className={cn(
            'flex flex-col gap-3 border-t px-4 py-3 sm:flex-row sm:items-center sm:justify-between',
            pendingCells > 0 ? 'border-amber-200 bg-amber-50' : 'border-slate-200 bg-slate-50',
          )}
        >
          <p className="text-sm text-slate-700" aria-live="polite">
            {pendingCells > 0 ? (
              <>
                <strong className="tabular-nums">{pendingCells}</strong> unsaved {pendingCells === 1 ? 'change' : 'changes'} across{' '}
                <strong className="tabular-nums">{pendingRoles}</strong> {pendingRoles === 1 ? 'role' : 'roles'}
              </>
            ) : (
              <span className="text-slate-500">All changes saved</span>
            )}
          </p>
          <div className="flex gap-2">
            <button type="button" className="btn-secondary" onClick={discard} disabled={pendingCells === 0 || saving}>
              <RotateCcw className="h-4 w-4" /> Discard
            </button>
            <button type="button" className="btn-primary" onClick={save} disabled={pendingCells === 0 || saving}>
              {saving ? <Loader2 className="h-4 w-4 animate-spin" /> : <Save className="h-4 w-4" />} {saving ? 'Saving…' : 'Save permissions'}
            </button>
          </div>
        </div>
      </div>
    </>
  )
}

function MatrixCheckbox({ checked, disabled, onChange, label }: { checked: boolean; disabled: boolean; onChange: () => void; label: string }) {
  return (
    <label className={cn('relative inline-flex', disabled ? 'cursor-not-allowed' : 'cursor-pointer')}>
      <input type="checkbox" className="peer sr-only" checked={checked} disabled={disabled} onChange={onChange} aria-label={label} />
      <span
        className={cn(
          'flex h-5 w-5 items-center justify-center rounded border transition-colors peer-focus-visible:ring-2 peer-focus-visible:ring-sky-500 peer-focus-visible:ring-offset-1',
          checked ? 'border-sky-700 bg-sky-700 text-white' : 'border-slate-300 bg-white',
          disabled && (checked ? 'border-slate-400 bg-slate-400' : 'bg-slate-100'),
          !disabled && !checked && 'hover:border-sky-500',
        )}
        aria-hidden
      >
        {checked && <Check className="h-3.5 w-3.5" strokeWidth={3} />}
      </span>
    </label>
  )
}
