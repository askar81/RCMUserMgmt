import { Check, ChevronDown, Menu } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useApp } from '../../context/AppContext'
import { useToast } from '../../context/ToastContext'
import { cn, fullName } from '../../lib/format'
import { Avatar } from '../ui/Avatar'
import { RoleBadge } from '../ui/RoleBadge'

interface HeaderProps {
  title: string
  subtitle: string
  onOpenMobileNav: () => void
}

export function Header({ title, subtitle, onOpenMobileNav }: HeaderProps) {
  return (
    <header className="sticky top-0 z-20 flex h-16 items-center gap-3 border-b border-slate-200 bg-white/90 px-4 backdrop-blur sm:px-6">
      <button type="button" onClick={onOpenMobileNav} className="-ml-1 rounded-md p-1.5 text-slate-500 hover:bg-slate-100 lg:hidden" aria-label="Open navigation">
        <Menu className="h-5 w-5" />
      </button>
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-semibold text-slate-900">{title}</p>
        <p className="hidden truncate text-xs text-slate-500 sm:block">{subtitle}</p>
      </div>
      <UserSwitcher />
    </header>
  )
}

/**
 * Simulates signing in as different users so RBAC gating can be demonstrated.
 * In production this would be replaced by the authenticated session.
 */
function UserSwitcher() {
  const { users, currentUser, getRole, switchUser } = useApp()
  const toast = useToast()
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const onDown = (e: MouseEvent) => {
      if (!ref.current?.contains(e.target as Node)) setOpen(false)
    }
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false)
    }
    document.addEventListener('mousedown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  const activeUsers = users.filter((u) => u.status === 'Active')
  const role = getRole(currentUser.roleId)

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-haspopup="menu"
        aria-expanded={open}
        className="flex items-center gap-2.5 rounded-lg py-1 pr-2 pl-1 hover:bg-slate-100"
      >
        <Avatar firstName={currentUser.firstName} lastName={currentUser.lastName} size="sm" />
        <span className="hidden text-left leading-tight md:block">
          <span className="block text-sm font-medium text-slate-900">{fullName(currentUser)}</span>
          <span className="block text-xs text-slate-500">{role?.name}</span>
        </span>
        <ChevronDown className="h-4 w-4 text-slate-400" />
      </button>

      {open && (
        <div role="menu" className="animate-fade-in absolute right-0 mt-2 w-80 max-w-[calc(100vw-2rem)] overflow-hidden rounded-xl border border-slate-200 bg-white shadow-xl">
          <div className="border-b border-slate-100 bg-slate-50 px-4 py-3">
            <p className="text-xs font-semibold tracking-wide text-slate-500 uppercase">Simulate signed-in user</p>
            <p className="mt-0.5 text-xs text-slate-500">Preview the app with another role&apos;s permissions.</p>
          </div>
          <ul className="max-h-80 overflow-y-auto py-1">
            {activeUsers.map((u) => {
              const selected = u.id === currentUser.id
              return (
                <li key={u.id}>
                  <button
                    type="button"
                    role="menuitemradio"
                    aria-checked={selected}
                    onClick={() => {
                      setOpen(false)
                      if (!selected) {
                        switchUser(u.id)
                        toast.notify('info', `Signed in as ${fullName(u)}`, `Viewing with ${getRole(u.roleId)?.name ?? 'no'} permissions.`)
                      }
                    }}
                    className={cn('flex w-full items-center gap-3 px-4 py-2 text-left hover:bg-slate-50', selected && 'bg-sky-50/60')}
                  >
                    <Avatar firstName={u.firstName} lastName={u.lastName} size="sm" />
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-sm font-medium text-slate-900">{fullName(u)}</span>
                      <RoleBadge role={getRole(u.roleId)} className="mt-0.5" />
                    </span>
                    {selected && <Check className="h-4 w-4 text-sky-600" />}
                  </button>
                </li>
              )
            })}
          </ul>
        </div>
      )}
    </div>
  )
}
