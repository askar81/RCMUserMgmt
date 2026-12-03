import { useState, type ReactNode } from 'react'
import { useApp } from '../../context/AppContext'
import { useToast } from '../../context/ToastContext'
import type { View } from '../../types'
import { ConfirmDialog } from '../ui/ConfirmDialog'
import { Header } from './Header'
import { NAV_ITEMS } from './navigation'
import { Sidebar } from './Sidebar'

interface AppLayoutProps {
  view: View
  onNavigate: (view: View) => void
  children: ReactNode
}

export function AppLayout({ view, onNavigate, children }: AppLayoutProps) {
  const { resetData } = useApp()
  const toast = useToast()
  const [mobileNavOpen, setMobileNavOpen] = useState(false)
  const [confirmReset, setConfirmReset] = useState(false)
  const item = NAV_ITEMS.find((n) => n.view === view) ?? NAV_ITEMS[0]

  return (
    <div className="flex min-h-full">
      <Sidebar
        view={view}
        onNavigate={(v) => {
          onNavigate(v)
          setMobileNavOpen(false)
        }}
        mobileOpen={mobileNavOpen}
        onCloseMobile={() => setMobileNavOpen(false)}
        onResetRequest={() => setConfirmReset(true)}
      />
      <div className="flex min-w-0 flex-1 flex-col">
        <Header title={item.label} subtitle={item.description} onOpenMobileNav={() => setMobileNavOpen(true)} />
        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-6 lg:px-8">{children}</main>
      </div>

      <ConfirmDialog
        open={confirmReset}
        title="Reset demo data?"
        message="All users, role permissions and activity will be restored to the original seed data. Any changes you made will be lost."
        confirmLabel="Reset data"
        onCancel={() => setConfirmReset(false)}
        onConfirm={async () => {
          setConfirmReset(false)
          const result = await resetData()
          if (!result.ok) return toast.error('Reset failed', result.error)
          onNavigate('dashboard')
          toast.success('Demo data reset', 'Seed users and the default role matrix were restored.')
        }}
      />
    </div>
  )
}
