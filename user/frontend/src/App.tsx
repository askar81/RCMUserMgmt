import { useEffect, useState } from 'react'
import { Dashboard } from './components/dashboard/Dashboard'
import { AppLayout } from './components/layout/AppLayout'
import { NAV_ITEMS } from './components/layout/navigation'
import { PermissionMatrix } from './components/roles/PermissionMatrix'
import { AccessDenied } from './components/ui/AccessDenied'
import { CreateUserPage } from './components/users/CreateUserPage'
import { UserTable } from './components/users/UserTable'
import { AppProvider, useApp } from './context/AppContext'
import { ToastProvider } from './context/ToastContext'
import type { View } from './types'

const VIEWS = NAV_ITEMS.map((n) => n.view)

function viewFromHash(): View {
  const hash = window.location.hash.replace(/^#\/?/, '') as View
  return VIEWS.includes(hash) ? hash : 'dashboard'
}

/** Lightweight hash router so views survive reloads and support back/forward. */
function useHashView(): [View, (v: View) => void] {
  const [view, setView] = useState<View>(viewFromHash)
  useEffect(() => {
    const onHash = () => setView(viewFromHash())
    window.addEventListener('hashchange', onHash)
    return () => window.removeEventListener('hashchange', onHash)
  }, [])
  const navigate = (v: View) => {
    if (v !== view) window.location.hash = `/${v}`
    window.scrollTo({ top: 0 })
  }
  return [view, navigate]
}

function Routes() {
  const [view, navigate] = useHashView()
  const { can, getPermission } = useApp()

  const item = NAV_ITEMS.find((n) => n.view === view)!
  const permissionLabel = item.permission ? getPermission(item.permission)?.label : undefined

  let content
  if (item.permission && !can(item.permission)) {
    content = <AccessDenied permission={permissionLabel ?? item.permission} />
  } else {
    switch (view) {
      case 'dashboard':
        content = <Dashboard />
        break
      case 'users':
        content = <UserTable onCreateUser={() => navigate('create-user')} />
        break
      case 'create-user':
        content = <CreateUserPage onViewDirectory={() => navigate('users')} />
        break
      case 'roles':
        content = <PermissionMatrix />
        break
    }
  }

  return (
    <AppLayout view={view} onNavigate={navigate}>
      {content}
    </AppLayout>
  )
}

export default function App() {
  return (
    <ToastProvider>
      <AppProvider>
        <Routes />
      </AppProvider>
    </ToastProvider>
  )
}
