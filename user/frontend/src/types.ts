export interface Permission {
  id: string
  label: string
  description: string
  category: string
}

export type RoleColor = 'blue' | 'orange' | 'aqua' | 'yellow' | 'magenta' | 'green'

export interface Role {
  id: string
  name: string
  description: string
  color: RoleColor
  permissions: string[]
  /** Human-readable restrictions shown in the permission preview. */
  restrictions: string[]
  /** Locked roles cannot be edited in the matrix (prevents admin lock-out). */
  locked: boolean
}

export type UserStatus = 'Active' | 'Inactive'

export interface User {
  id: string
  /** Unique lowercase login name; other RCM services look up access by it. */
  username: string
  firstName: string
  lastName: string
  email: string
  employeeId: string
  department: string
  roleId: string
  status: UserStatus
  createdAt: string
  /** Simulated session flag used for the "Active Sessions" metric. */
  online: boolean
  /** True grants every client, including clients created later. */
  allClients: boolean
  /** RCM Charge client codes the user may access when `allClients` is false. */
  clientCodes: string[]
  /** Whether a password is set. The hash itself never leaves the server. */
  hasPassword: boolean
  passwordChangedAt: string | null
}

export type UserInput = Pick<
  User,
  'username' | 'firstName' | 'lastName' | 'email' | 'employeeId' | 'department' | 'roleId' | 'allClients' | 'clientCodes'
>

/** A client from RCM Charge's Client Dictionary. Users are granted its immutable `clientCode`. */
export interface Client {
  clientId: number
  clientCode: string
  name: string
  active: boolean
}

/** GET /api/clients. `available` is false when RCM Charge can't be reached. */
export interface ClientDirectory {
  available: boolean
  clients: Client[]
  message: string | null
}

export type ActivityType =
  | 'user_created'
  | 'user_updated'
  | 'user_deleted'
  | 'status_changed'
  | 'role_assigned'
  | 'clients_changed'
  | 'password_set'
  | 'permissions_updated'
  | 'data_reset'

export interface ActivityEntry {
  id: string
  type: ActivityType
  timestamp: string
  actor: string
  message: string
}

/** Snapshot returned by GET /api/state and by every mutation. */
export interface AccessState {
  users: User[]
  roles: Role[]
  permissions: Permission[]
  departments: string[]
  activity: ActivityEntry[]
}

export type View = 'dashboard' | 'users' | 'create-user' | 'roles'
