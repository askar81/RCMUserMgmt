import { cn } from '../../lib/format'
import { ROLE_STYLES } from '../../lib/roleStyles'
import type { Role } from '../../types'

export function RoleBadge({ role, className }: { role: Role | undefined; className?: string }) {
  if (!role) return <span className="text-xs text-slate-400">Unassigned</span>
  const s = ROLE_STYLES[role.color]
  return (
    <span className={cn('inline-flex items-center gap-1.5 whitespace-nowrap rounded-full px-2.5 py-0.5 text-xs font-medium ring-1 ring-inset', s.badge, className)}>
      <span className={cn('h-1.5 w-1.5 rounded-full', s.dot)} aria-hidden />
      {role.name}
    </span>
  )
}
