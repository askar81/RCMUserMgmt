import { Ban, CheckCircle2, MinusCircle, ShieldQuestion } from 'lucide-react'
import { useApp } from '../../context/AppContext'
import { groupByCategory } from '../../data/permissions'
import { cn } from '../../lib/format'
import type { Role } from '../../types'
import { RoleBadge } from '../ui/RoleBadge'

/** Visual checklist of what a role can and cannot do, grouped by RCM function. */
export function PermissionPreview({ role }: { role: Role | undefined }) {
  const { permissions: catalog } = useApp()
  if (!role) {
    return (
      <div className="flex h-full flex-col items-center justify-center rounded-xl border border-dashed border-slate-300 bg-slate-50/60 px-6 py-12 text-center">
        <ShieldQuestion className="h-8 w-8 text-slate-400" aria-hidden />
        <p className="mt-3 text-sm font-medium text-slate-700">No role selected</p>
        <p className="mt-1 text-sm text-slate-500">Choose a role to preview the permissions this user will receive.</p>
      </div>
    )
  }

  const granted = new Set(role.permissions)

  return (
    <div className="rounded-xl border border-slate-200 bg-slate-50/60">
      <div className="border-b border-slate-200 px-5 py-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <RoleBadge role={role} />
          <span className="text-xs font-medium text-slate-600 tabular-nums">
            {granted.size} of {catalog.length} permissions
          </span>
        </div>
        <p className="mt-2 text-sm text-slate-600">{role.description}</p>
      </div>

      <div className="space-y-4 px-5 py-4">
        {groupByCategory(catalog).map(({ category, permissions }) => {
          const count = permissions.filter((p) => granted.has(p.id)).length
          return (
            <div key={category}>
              <div className="mb-1.5 flex items-center justify-between">
                <h4 className="text-xs font-semibold tracking-wide text-slate-500 uppercase">{category}</h4>
                <span className={cn('text-xs tabular-nums', count ? 'text-emerald-700' : 'text-slate-400')}>
                  {count}/{permissions.length}
                </span>
              </div>
              <ul className="space-y-1">
                {permissions.map((p) => {
                  const ok = granted.has(p.id)
                  return (
                    <li key={p.id} className="flex items-start gap-2 text-sm">
                      {ok ? (
                        <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600" aria-label="Granted" />
                      ) : (
                        <MinusCircle className="mt-0.5 h-4 w-4 shrink-0 text-slate-300" aria-label="Not granted" />
                      )}
                      <span className={ok ? 'text-slate-800' : 'text-slate-400'}>{p.label}</span>
                    </li>
                  )
                })}
              </ul>
            </div>
          )
        })}
      </div>

      {role.restrictions.length > 0 && (
        <div className="border-t border-slate-200 px-5 py-4">
          <h4 className="flex items-center gap-1.5 text-xs font-semibold tracking-wide text-red-700 uppercase">
            <Ban className="h-3.5 w-3.5" aria-hidden /> Explicitly restricted from
          </h4>
          <ul className="mt-2 flex flex-wrap gap-1.5">
            {role.restrictions.map((r) => (
              <li key={r} className="rounded-md bg-red-50 px-2 py-0.5 text-xs font-medium text-red-700 ring-1 ring-red-200 ring-inset">
                {r}
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  )
}
