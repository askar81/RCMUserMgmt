import type { AccessState, ActivityEntry, ClientDirectory, Permission, Role, User, UserInput } from '../types'

export class ApiError extends Error {
  readonly status: number
  readonly fieldErrors: Record<string, string>

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message)
    this.status = status
    this.fieldErrors = fieldErrors
  }
}

async function request<T = void>(path: string, init: RequestInit & { actorId?: string } = {}): Promise<T> {
  const { actorId, headers, ...rest } = init
  let res: Response
  try {
    res = await fetch(`/api${path}`, {
      ...rest,
      headers: {
        Accept: 'application/json',
        ...(rest.body ? { 'Content-Type': 'application/json' } : {}),
        ...(actorId ? { 'X-User-Id': actorId } : {}),
        ...headers,
      },
    })
  } catch {
    throw new ApiError(0, 'Cannot reach the user management service. Check that the backend is running.')
  }
  if (!res.ok) {
    const body = (await res.json().catch(() => null)) as { message?: string; fieldErrors?: Record<string, string> } | null
    throw new ApiError(res.status, body?.message ?? `Request failed (${res.status})`, body?.fieldErrors ?? {})
  }
  // 204 No Content (deletes, resets) has no body.
  if (res.status === 204) return undefined as T
  return (await res.json()) as T
}

const json = (body: unknown) => JSON.stringify(body)

/**
 * Client for the RCM User Management API gateway. Each list comes from the service that owns it
 * (identity, access, audit); `state()` loads them in parallel into one snapshot for the app.
 */
export const api = {
  state: async (): Promise<AccessState> => {
    let users: User[]
    try {
      users = await request<User[]>('/users')
    } catch (e) {
      // The pre-gateway monolith has no GET /api/users, only the combined /api/state.
      if (e instanceof ApiError && (e.status === 404 || e.status === 405)) return request<AccessState>('/state')
      throw e
    }
    const [roles, permissions, departments, activity] = await Promise.all([
      request<Role[]>('/roles'),
      request<Permission[]>('/permissions'),
      request<string[]>('/departments'),
      request<ActivityEntry[]>('/activity'),
    ])
    return { users, roles, permissions, departments, activity }
  },
  clients: () => request<ClientDirectory>('/clients'),
  createUser: (actorId: string, input: UserInput) => request('/users', { method: 'POST', body: json(input), actorId }),
  updateUser: (actorId: string, id: string, input: UserInput) =>
    request(`/users/${encodeURIComponent(id)}`, { method: 'PUT', body: json(input), actorId }),
  setPassword: (actorId: string, id: string, password: string) =>
    request(`/users/${encodeURIComponent(id)}/password`, { method: 'PUT', body: json({ password }), actorId }),
  deleteUser: (actorId: string, id: string) => request(`/users/${encodeURIComponent(id)}`, { method: 'DELETE', actorId }),
  toggleStatus: (actorId: string, id: string) =>
    request(`/users/${encodeURIComponent(id)}/toggle-status`, { method: 'POST', actorId }),
  updateRolePermissions: (actorId: string, changes: Record<string, string[]>) =>
    request('/roles/permissions', { method: 'PUT', body: json(changes), actorId }),
  reset: (actorId: string) => request('/reset', { method: 'POST', actorId }),
}
