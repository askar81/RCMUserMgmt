import { LayoutDashboard, ShieldCheck, UserPlus, Users, type LucideIcon } from 'lucide-react'
import { P } from '../../data/permissions'
import type { View } from '../../types'

export interface NavItem {
  view: View
  label: string
  icon: LucideIcon
  /** Permission required to see and open this view; undefined = available to everyone. */
  permission?: string
  description: string
}

export const NAV_ITEMS: NavItem[] = [
  { view: 'dashboard', label: 'Dashboard', icon: LayoutDashboard, description: 'Overview of users, sessions and recent changes' },
  { view: 'users', label: 'User Directory', icon: Users, permission: P.USERS_VIEW, description: 'Search, filter and manage user accounts' },
  { view: 'create-user', label: 'Create User', icon: UserPlus, permission: P.USERS_CREATE, description: 'Provision a new RCM user account' },
  { view: 'roles', label: 'Roles & Permissions', icon: ShieldCheck, permission: P.ROLES_MANAGE, description: 'Configure the role-based access matrix' },
]
