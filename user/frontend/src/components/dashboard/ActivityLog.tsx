import { Building2, KeyRound, LockKeyhole, RotateCcw, ShieldCheck, Trash2, UserCog, UserPlus, type LucideIcon } from 'lucide-react'
import { useState } from 'react'
import { formatRelative } from '../../lib/format'
import type { ActivityEntry, ActivityType } from '../../types'

const TYPE_META: Record<ActivityType, { icon: LucideIcon; tone: string; label: string }> = {
  user_created: { icon: UserPlus, tone: 'bg-emerald-50 text-emerald-700', label: 'User created' },
  user_updated: { icon: UserCog, tone: 'bg-slate-100 text-slate-700', label: 'Profile updated' },
  user_deleted: { icon: Trash2, tone: 'bg-red-50 text-red-700', label: 'User deleted' },
  status_changed: { icon: KeyRound, tone: 'bg-amber-50 text-amber-700', label: 'Status changed' },
  role_assigned: { icon: UserCog, tone: 'bg-sky-50 text-sky-700', label: 'Role assigned' },
  password_set: { icon: LockKeyhole, tone: 'bg-violet-50 text-violet-700', label: 'Password set' },
  clients_changed: { icon: Building2, tone: 'bg-teal-50 text-teal-700', label: 'Client access changed' },
  permissions_updated: { icon: ShieldCheck, tone: 'bg-indigo-50 text-indigo-700', label: 'Permissions updated' },
  data_reset: { icon: RotateCcw, tone: 'bg-slate-100 text-slate-700', label: 'System' },
}

const COLLAPSED_COUNT = 7

export function ActivityLog({ entries }: { entries: ActivityEntry[] }) {
  const [expanded, setExpanded] = useState(false)
  const visible = expanded ? entries : entries.slice(0, COLLAPSED_COUNT)

  return (
    <section className="card flex flex-col">
      <div className="flex items-center justify-between border-b border-slate-200 px-5 py-4">
        <div>
          <h2 className="text-sm font-semibold text-slate-900">Recent activity</h2>
          <p className="text-xs text-slate-500">User provisioning and permission changes</p>
        </div>
        <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600 tabular-nums">{entries.length}</span>
      </div>

      {entries.length === 0 ? (
        <p className="px-5 py-10 text-center text-sm text-slate-500">No activity recorded yet.</p>
      ) : (
        <ol className="divide-y divide-slate-100">
          {visible.map((entry) => {
            const meta = TYPE_META[entry.type]
            const Icon = meta.icon
            return (
              <li key={entry.id} className="flex gap-3 px-5 py-3">
                <span className={`mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-full ${meta.tone}`}>
                  <Icon className="h-4 w-4" aria-hidden />
                </span>
                <div className="min-w-0 flex-1">
                  <p className="text-sm text-slate-800">{entry.message}</p>
                  <p className="mt-0.5 text-xs text-slate-500">
                    {meta.label} · by {entry.actor} ·{' '}
                    <time dateTime={entry.timestamp} title={new Date(entry.timestamp).toLocaleString()}>
                      {formatRelative(entry.timestamp)}
                    </time>
                  </p>
                </div>
              </li>
            )
          })}
        </ol>
      )}

      {entries.length > COLLAPSED_COUNT && (
        <button
          type="button"
          onClick={() => setExpanded((e) => !e)}
          className="border-t border-slate-200 px-5 py-3 text-sm font-medium text-sky-700 hover:bg-slate-50"
        >
          {expanded ? 'Show less' : `Show all ${entries.length} entries`}
        </button>
      )}
    </section>
  )
}
