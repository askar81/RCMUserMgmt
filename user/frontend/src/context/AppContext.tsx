import { AlertTriangle, Loader2 } from 'lucide-react'
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, ApiError } from '../lib/api'
import type { AccessState, ActivityEntry, ClientDirectory, Permission, Role, User, UserInput } from '../types'

export type Result = { ok: true } | { ok: false; error: string; fieldErrors: Record<string, string> }

interface AppContextValue {
  users: User[]
  roles: Role[]
  permissions: Permission[]
  departments: string[]
  activity: ActivityEntry[]
  /** Clients from RCM Charge; null until the first response arrives. */
  clientDirectory: ClientDirectory | null
  /** Display name for a client code, falling back to the code itself. */
  clientName: (code: string) => string
  currentUser: User
  currentRole: Role | undefined
  /** Returns true when the signed-in user's role grants the permission. */
  can: (permissionId: string) => boolean
  getRole: (roleId: string) => Role | undefined
  getPermission: (permissionId: string) => Permission | undefined
  createUser: (input: UserInput) => Promise<Result>
  updateUser: (id: string, input: UserInput) => Promise<Result>
  deleteUser: (id: string) => Promise<Result>
  setUserPassword: (id: string, password: string) => Promise<Result>
  toggleUserStatus: (id: string) => Promise<Result>
  updateRolePermissions: (changes: Record<string, string[]>) => Promise<Result>
  switchUser: (id: string) => void
  resetData: () => Promise<Result>
}

const AppContext = createContext<AppContextValue | null>(null)

/** How long after a change to reload again, to show audit entries delivered by the services' outboxes. */
const AUDIT_DELIVERY_MS = 2500

/** The simulated signed-in user is a per-browser convenience, so it stays in localStorage. */
const CURRENT_USER_KEY = 'rcm-access-control:current-user'

function readCurrentUserId(): string | null {
  try {
    return localStorage.getItem(CURRENT_USER_KEY)
  } catch {
    return null
  }
}

function writeCurrentUserId(id: string) {
  try {
    localStorage.setItem(CURRENT_USER_KEY, id)
  } catch {
    // Storage unavailable; the choice just won't survive a reload.
  }
}

function toResult(e: unknown): Result {
  if (e instanceof ApiError) return { ok: false, error: e.message, fieldErrors: e.fieldErrors }
  return { ok: false, error: 'Unexpected error. Please try again.', fieldErrors: {} }
}

export function AppProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AccessState | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [clientDirectory, setClientDirectory] = useState<ClientDirectory | null>(null)
  const [currentUserId, setCurrentUserId] = useState<string | null>(readCurrentUserId)

  // Loaded separately so an RCM Charge outage never blocks user management.
  const loadClients = useCallback(async () => {
    try {
      setClientDirectory(await api.clients())
    } catch (e) {
      setClientDirectory({ available: false, clients: [], message: e instanceof ApiError ? e.message : 'Could not load clients.' })
    }
  }, [])

  const load = useCallback(async () => {
    void loadClients()
    try {
      setState(await api.state())
      setLoadError(null)
    } catch (e) {
      setLoadError(e instanceof ApiError ? e.message : 'Could not load data.')
    }
  }, [loadClients])

  useEffect(() => {
    // oxlint-disable-next-line react/set-state-in-effect -- initial fetch; state is set after the request resolves
    void load()
    // Pick up changes made elsewhere (other admins, other tabs) when the window regains focus.
    const onFocus = () => void load()
    window.addEventListener('focus', onFocus)
    return () => window.removeEventListener('focus', onFocus)
  }, [load])

  const users = state?.users
  const roles = state?.roles

  // Fall back to an active admin (or any active user) when the stored user no longer exists.
  const currentUser = useMemo(() => {
    if (!users) return undefined
    return (
      users.find((u) => u.id === currentUserId && u.status === 'Active') ??
      users.find((u) => u.status === 'Active' && roles?.find((r) => r.id === u.roleId)?.locked) ??
      users.find((u) => u.status === 'Active') ??
      users[0]
    )
  }, [users, roles, currentUserId])

  const currentRole = roles?.find((r) => r.id === currentUser?.roleId)
  const actorId = currentUser?.id ?? ''

  const can = useCallback((permissionId: string) => !!currentRole?.permissions.includes(permissionId), [currentRole])
  const getRole = useCallback((roleId: string) => roles?.find((r) => r.id === roleId), [roles])
  const getPermission = useCallback((id: string) => state?.permissions.find((p) => p.id === id), [state?.permissions])
  const clientName = useCallback(
    (code: string) => clientDirectory?.clients.find((c) => c.clientCode === code)?.name ?? code,
    [clientDirectory],
  )

  /**
   * Runs a change, then reloads every list: one change can touch several services (e.g. a new user also
   * adds an activity entry, which audit-service records a moment later).
   */
  const mutate = useCallback(async (call: () => Promise<unknown>): Promise<Result> => {
    try {
      await call()
    } catch (e) {
      return toResult(e)
    }
    try {
      setState(await api.state())
    } catch {
      // The change succeeded; the next load (or window focus) will refresh the view.
    }
    // Audit entries reach audit-service through each service's outbox within ~2 seconds.
    window.setTimeout(() => {
      api.state().then(setState, () => {})
    }, AUDIT_DELIVERY_MS)
    return { ok: true }
  }, [])

  const createUser = useCallback((input: UserInput) => mutate(() => api.createUser(actorId, input)), [mutate, actorId])
  const updateUser = useCallback((id: string, input: UserInput) => mutate(() => api.updateUser(actorId, id, input)), [mutate, actorId])
  const deleteUser = useCallback((id: string) => mutate(() => api.deleteUser(actorId, id)), [mutate, actorId])
  const setUserPassword = useCallback(
    (id: string, password: string) => mutate(() => api.setPassword(actorId, id, password)),
    [mutate, actorId],
  )
  const toggleUserStatus = useCallback((id: string) => mutate(() => api.toggleStatus(actorId, id)), [mutate, actorId])
  const updateRolePermissions = useCallback(
    (changes: Record<string, string[]>) => mutate(() => api.updateRolePermissions(actorId, changes)),
    [mutate, actorId],
  )
  const resetData = useCallback(() => mutate(() => api.reset(actorId)), [mutate, actorId])

  const switchUser = useCallback((id: string) => {
    setCurrentUserId(id)
    writeCurrentUserId(id)
  }, [])

  const value = useMemo<AppContextValue | null>(() => {
    if (!state || !currentUser) return null
    return {
      users: state.users,
      roles: state.roles,
      permissions: state.permissions,
      departments: state.departments,
      activity: state.activity,
      clientDirectory,
      clientName,
      currentUser,
      currentRole,
      can,
      getRole,
      getPermission,
      createUser,
      updateUser,
      deleteUser,
      setUserPassword,
      toggleUserStatus,
      updateRolePermissions,
      switchUser,
      resetData,
    }
  }, [state, clientDirectory, clientName, currentUser, currentRole, can, getRole, getPermission, createUser, updateUser, deleteUser, setUserPassword, toggleUserStatus, updateRolePermissions, switchUser, resetData])

  if (!value) {
    return <StartupScreen error={loadError} onRetry={() => void load()} />
  }
  return <AppContext.Provider value={value}>{children}</AppContext.Provider>
}

function StartupScreen({ error, onRetry }: { error: string | null; onRetry: () => void }) {
  return (
    <div className="flex min-h-full items-center justify-center p-6">
      {error ? (
        <div className="card max-w-md p-8 text-center">
          <span className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-red-50">
            <AlertTriangle className="h-6 w-6 text-red-600" />
          </span>
          <h1 className="mt-4 text-lg font-semibold text-slate-900">Service unavailable</h1>
          <p className="mt-1 text-sm text-slate-600">{error}</p>
          <button type="button" onClick={onRetry} className="btn-primary mt-6">
            Retry
          </button>
        </div>
      ) : (
        <p className="flex items-center gap-2 text-sm text-slate-500" role="status">
          <Loader2 className="h-4 w-4 animate-spin" /> Loading access data…
        </p>
      )}
    </div>
  )
}

// oxlint-disable-next-line react/only-export-components -- hook is colocated with its provider
export function useApp(): AppContextValue {
  const ctx = useContext(AppContext)
  if (!ctx) throw new Error('useApp must be used within <AppProvider>')
  return ctx
}
