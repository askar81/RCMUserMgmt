import { Activity, Lock, RotateCcw, X } from 'lucide-react'
import { useApp } from '../../context/AppContext'
import { cn } from '../../lib/format'
import type { View } from '../../types'
import { NAV_ITEMS } from './navigation'

interface SidebarProps {
  view: View
  onNavigate: (view: View) => void
  mobileOpen: boolean
  onCloseMobile: () => void
  onResetRequest: () => void
}

export function Sidebar({ view, onNavigate, mobileOpen, onCloseMobile, onResetRequest }: SidebarProps) {
  const { can } = useApp()

  return (
    <>
      {mobileOpen && <div className="animate-fade-in fixed inset-0 z-30 bg-slate-900/50 lg:hidden" onClick={onCloseMobile} aria-hidden />}
      <aside
        className={cn(
          'fixed inset-y-0 left-0 z-40 flex w-64 flex-col bg-slate-900 text-slate-300 transition-transform lg:sticky lg:top-0 lg:h-screen lg:self-start lg:translate-x-0',
          mobileOpen ? 'translate-x-0' : '-translate-x-full',
        )}
        aria-label="Primary"
      >
        <div className="flex h-16 items-center justify-between border-b border-slate-800 px-5">
          <div className="flex items-center gap-2.5">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-sky-600">
              <Activity className="h-4.5 w-4.5 text-white" />
            </span>
            <div className="leading-tight">
              <p className="text-sm font-semibold text-white">MedRev RCM</p>
              <p className="text-[11px] text-slate-400">Access Control</p>
            </div>
          </div>
          <button type="button" onClick={onCloseMobile} className="rounded p-1 text-slate-400 hover:text-white lg:hidden" aria-label="Close navigation">
            <X className="h-5 w-5" />
          </button>
        </div>

        <nav className="flex-1 space-y-1 overflow-y-auto px-3 py-4">
          <p className="px-3 pb-2 text-[11px] font-semibold tracking-wider text-slate-500 uppercase">Identity & Access</p>
          {NAV_ITEMS.map((item) => {
            const allowed = !item.permission || can(item.permission)
            const active = view === item.view
            const Icon = item.icon
            return (
              <button
                key={item.view}
                type="button"
                onClick={() => onNavigate(item.view)}
                aria-current={active ? 'page' : undefined}
                title={allowed ? undefined : 'Your role does not have access to this area'}
                className={cn(
                  'group flex w-full items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors',
                  active ? 'bg-slate-800 text-white' : 'hover:bg-slate-800/60 hover:text-white',
                  !allowed && 'opacity-50',
                )}
              >
                <Icon className={cn('h-4.5 w-4.5', active ? 'text-sky-400' : 'text-slate-400 group-hover:text-slate-300')} />
                <span className="flex-1 text-left">{item.label}</span>
                {!allowed && <Lock className="h-3.5 w-3.5 text-slate-500" aria-label="Restricted" />}
              </button>
            )
          })}
        </nav>

        <div className="border-t border-slate-800 p-3">
          <button
            type="button"
            onClick={onResetRequest}
            className="flex w-full items-center gap-3 rounded-lg px-3 py-2 text-sm text-slate-400 transition-colors hover:bg-slate-800/60 hover:text-white"
          >
            <RotateCcw className="h-4 w-4" />
            Reset demo data
          </button>
          <p className="px-3 pt-2 text-[11px] text-slate-500">HIPAA-aligned RBAC · v1.0</p>
        </div>
      </aside>
    </>
  )
}
