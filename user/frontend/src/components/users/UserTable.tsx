import { ArrowDown, ArrowUp, ArrowUpDown, ChevronLeft, Globe2, ChevronRight, Pencil, Search, Trash2, UserPlus, Users, X } from 'lucide-react'
import { useMemo, useState, type ReactNode } from 'react'
import { useApp } from '../../context/AppContext'
import { useToast } from '../../context/ToastContext'
import { P } from '../../data/permissions'
import { cn, formatDate, fullName } from '../../lib/format'
import type { User, UserStatus } from '../../types'
import { Avatar } from '../ui/Avatar'
import { ConfirmDialog } from '../ui/ConfirmDialog'
import { Modal } from '../ui/Modal'
import { PageHeader } from '../ui/PageHeader'
import { RoleBadge } from '../ui/RoleBadge'
import { Switch } from '../ui/Switch'
import { PasswordSection } from './PasswordSection'
import { UserForm } from './UserForm'

type SortKey = 'name' | 'email' | 'role' | 'status' | 'createdAt'
type SortDir = 'asc' | 'desc'

const PAGE_SIZE = 8

export function UserTable({ onCreateUser }: { onCreateUser: () => void }) {
  const { users, roles, clientDirectory, clientName, getRole, can, currentUser, toggleUserStatus, deleteUser, updateUser } = useApp()
  const toast = useToast()

  const [query, setQuery] = useState('')
  const [roleFilter, setRoleFilter] = useState('all')
  const [statusFilter, setStatusFilter] = useState<'all' | UserStatus>('all')
  const [clientFilter, setClientFilter] = useState('all')
  const [sort, setSort] = useState<{ key: SortKey; dir: SortDir }>({ key: 'createdAt', dir: 'desc' })
  const [page, setPage] = useState(1)
  const [editing, setEditing] = useState<User | null>(null)
  const [deleting, setDeleting] = useState<User | null>(null)

  const canEdit = can(P.USERS_EDIT)
  const canDelete = can(P.USERS_DELETE)
  const canCreate = can(P.USERS_CREATE)

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    const roleName = (u: User) => getRole(u.roleId)?.name ?? ''
    const list = users.filter((u) => {
      if (roleFilter !== 'all' && u.roleId !== roleFilter) return false
      if (statusFilter !== 'all' && u.status !== statusFilter) return false
      if (clientFilter !== 'all' && !u.allClients && !u.clientCodes.includes(clientFilter)) return false
      if (!q) return true
      return [fullName(u), u.username, u.email, u.employeeId, u.department, roleName(u), ...u.clientCodes].some((v) => v.toLowerCase().includes(q))
    })
    const value = (u: User): string => {
      switch (sort.key) {
        case 'name': return `${u.lastName} ${u.firstName}`.toLowerCase()
        case 'email': return u.email
        case 'role': return roleName(u)
        case 'status': return u.status
        case 'createdAt': return u.createdAt
      }
    }
    return [...list].sort((a, b) => value(a).localeCompare(value(b)) * (sort.dir === 'asc' ? 1 : -1))
  }, [users, query, roleFilter, statusFilter, clientFilter, sort, getRole])

  const pageCount = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE))
  const currentPage = Math.min(page, pageCount)
  const pageRows = filtered.slice((currentPage - 1) * PAGE_SIZE, currentPage * PAGE_SIZE)
  const hasFilters = query !== '' || roleFilter !== 'all' || statusFilter !== 'all' || clientFilter !== 'all'

  // Clients from RCM Charge plus any codes already granted, so the filter works during a Charge outage too.
  const clientOptions = useMemo(() => {
    const codes = new Set([...(clientDirectory?.clients.map((c) => c.clientCode) ?? []), ...users.flatMap((u) => u.clientCodes)])
    return [...codes].sort()
  }, [clientDirectory, users])

  const resetPage = () => setPage(1)
  const clearFilters = () => {
    setQuery('')
    setRoleFilter('all')
    setStatusFilter('all')
    setClientFilter('all')
    resetPage()
  }

  const toggleSort = (key: SortKey) =>
    setSort((s) => (s.key === key ? { key, dir: s.dir === 'asc' ? 'desc' : 'asc' } : { key, dir: key === 'createdAt' ? 'desc' : 'asc' }))

  const handleToggle = async (u: User) => {
    const result = await toggleUserStatus(u.id)
    if (!result.ok) return toast.error('Status not changed', result.error)
    const nowActive = u.status !== 'Active'
    toast.success(`${fullName(u)} ${nowActive ? 'activated' : 'deactivated'}`, nowActive ? 'The user can sign in again.' : 'Active sessions have been revoked.')
  }

  const handleDelete = async () => {
    if (!deleting) return
    const result = await deleteUser(deleting.id)
    if (result.ok) toast.success('User deleted', `${fullName(deleting)} has been removed.`)
    else toast.error('Delete failed', result.error)
    setDeleting(null)
  }

  const counts = {
    total: users.length,
    active: users.filter((u) => u.status === 'Active').length,
  }

  return (
    <>
      <PageHeader
        title="User Directory"
        description={`${counts.total} users · ${counts.active} active · ${counts.total - counts.active} inactive`}
        actions={
          canCreate && (
            <button type="button" className="btn-primary" onClick={onCreateUser}>
              <UserPlus className="h-4 w-4" /> New user
            </button>
          )
        }
      />

      <div className="card overflow-hidden">
        {/* Toolbar */}
        <div className="flex flex-col gap-3 border-b border-slate-200 p-4 md:flex-row md:items-center">
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-slate-400" aria-hidden />
            <input
              type="search"
              value={query}
              onChange={(e) => {
                setQuery(e.target.value)
                resetPage()
              }}
              placeholder="Search name, username, email, employee ID, department…"
              aria-label="Search users"
              className="input pl-9"
            />
          </div>
          <div className="flex flex-wrap gap-3">
            <select
              aria-label="Filter by role"
              className="input w-auto min-w-44"
              value={roleFilter}
              onChange={(e) => {
                setRoleFilter(e.target.value)
                resetPage()
              }}
            >
              <option value="all">All roles</option>
              {roles.map((r) => (
                <option key={r.id} value={r.id}>{r.name}</option>
              ))}
            </select>
            <select
              aria-label="Filter by status"
              className="input w-auto"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value as 'all' | UserStatus)
                resetPage()
              }}
            >
              <option value="all">All statuses</option>
              <option value="Active">Active</option>
              <option value="Inactive">Inactive</option>
            </select>
            <select
              aria-label="Filter by client access"
              className="input w-auto min-w-40"
              value={clientFilter}
              onChange={(e) => {
                setClientFilter(e.target.value)
                resetPage()
              }}
            >
              <option value="all">Any client</option>
              {clientOptions.map((code) => (
                <option key={code} value={code}>
                  Access to {clientName(code) === code ? code : `${clientName(code)} (${code})`}
                </option>
              ))}
            </select>
            {hasFilters && (
              <button type="button" onClick={clearFilters} className="btn-secondary px-3">
                <X className="h-4 w-4" /> Clear
              </button>
            )}
          </div>
        </div>

        {/* Table */}
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-200 text-sm">
            <thead className="bg-slate-50">
              <tr>
                <SortHeader label="Name" sortKey="name" sort={sort} onSort={toggleSort} />
                <SortHeader label="Email" sortKey="email" sort={sort} onSort={toggleSort} className="hidden xl:table-cell" />
                <SortHeader label="Role" sortKey="role" sort={sort} onSort={toggleSort} />
                <th scope="col" className="hidden px-4 py-3 text-left text-xs font-semibold tracking-wide text-slate-500 uppercase lg:table-cell">Clients</th>
                <SortHeader label="Status" sortKey="status" sort={sort} onSort={toggleSort} />
                <SortHeader label="Date Created" sortKey="createdAt" sort={sort} onSort={toggleSort} className="hidden lg:table-cell" />
                <th scope="col" className="px-4 py-3 text-right text-xs font-semibold tracking-wide text-slate-500 uppercase">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {pageRows.map((u) => {
                const isSelf = u.id === currentUser.id
                return (
                  <tr key={u.id} className={cn('transition-colors hover:bg-slate-50/70', u.status === 'Inactive' && 'bg-slate-50/40')}>
                    <td className="px-4 py-3">
                      <div className="flex items-center gap-3">
                        <Avatar firstName={u.firstName} lastName={u.lastName} online={u.online && u.status === 'Active'} />
                        <div className="min-w-0">
                          <p className={cn('font-medium', u.status === 'Inactive' ? 'text-slate-500' : 'text-slate-900')}>
                            {fullName(u)}
                            {isSelf && <span className="ml-2 rounded bg-sky-100 px-1.5 py-0.5 text-[10px] font-semibold text-sky-800 uppercase">You</span>}
                          </p>
                          <p className="text-xs text-slate-500">
                            <span className="font-mono">{u.username}</span> · <span className="font-mono">{u.employeeId}</span> · {u.department}
                          </p>
                          <p className="truncate text-xs text-slate-500 xl:hidden">{u.email}</p>
                        </div>
                      </div>
                    </td>
                    <td className="hidden px-4 py-3 text-slate-600 xl:table-cell">{u.email}</td>
                    <td className="px-4 py-3"><RoleBadge role={getRole(u.roleId)} /></td>
                    <td className="hidden px-4 py-3 lg:table-cell"><ClientScope allClients={u.allClients} codes={u.clientCodes} nameOf={clientName} /></td>
                    <td className="px-4 py-3">
                      <div className="flex items-center gap-2.5">
                        <Switch
                          checked={u.status === 'Active'}
                          onChange={() => handleToggle(u)}
                          label={`${u.status === 'Active' ? 'Deactivate' : 'Activate'} ${fullName(u)}`}
                          disabled={!canEdit || isSelf}
                          title={!canEdit ? 'Requires Edit Users permission' : isSelf ? 'You cannot deactivate yourself' : undefined}
                        />
                        <span className={cn('text-xs font-medium', u.status === 'Active' ? 'text-emerald-700' : 'text-slate-500')}>{u.status}</span>
                      </div>
                    </td>
                    <td className="hidden px-4 py-3 whitespace-nowrap text-slate-600 lg:table-cell">{formatDate(u.createdAt)}</td>
                    <td className="px-4 py-3">
                      <div className="flex justify-end gap-1">
                        <IconButton label={`Edit ${fullName(u)}`} disabled={!canEdit} onClick={() => setEditing(u)} disabledReason="Requires Edit Users permission">
                          <Pencil className="h-4 w-4" />
                        </IconButton>
                        <IconButton
                          label={`Delete ${fullName(u)}`}
                          danger
                          disabled={!canDelete || isSelf}
                          onClick={() => setDeleting(u)}
                          disabledReason={isSelf ? 'You cannot delete yourself' : 'Requires Delete Users permission'}
                        >
                          <Trash2 className="h-4 w-4" />
                        </IconButton>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>

          {filtered.length === 0 && (
            <div className="flex flex-col items-center px-6 py-14 text-center">
              <Users className="h-8 w-8 text-slate-300" aria-hidden />
              <p className="mt-3 text-sm font-medium text-slate-700">No users match your filters</p>
              <p className="mt-1 text-sm text-slate-500">Try a different search term or clear the filters.</p>
              {hasFilters && (
                <button type="button" onClick={clearFilters} className="btn-secondary mt-4">Clear filters</button>
              )}
            </div>
          )}
        </div>

        {/* Pagination */}
        {filtered.length > 0 && (
          <div className="flex items-center justify-between gap-3 border-t border-slate-200 px-4 py-3 text-sm text-slate-600">
            <p>
              Showing <span className="font-medium text-slate-900">{(currentPage - 1) * PAGE_SIZE + 1}</span>–
              <span className="font-medium text-slate-900">{Math.min(currentPage * PAGE_SIZE, filtered.length)}</span> of{' '}
              <span className="font-medium text-slate-900">{filtered.length}</span>
            </p>
            <div className="flex items-center gap-1">
              <IconButton label="Previous page" disabled={currentPage === 1} onClick={() => setPage(currentPage - 1)}>
                <ChevronLeft className="h-4 w-4" />
              </IconButton>
              <span className="px-2 tabular-nums">{currentPage} / {pageCount}</span>
              <IconButton label="Next page" disabled={currentPage === pageCount} onClick={() => setPage(currentPage + 1)}>
                <ChevronRight className="h-4 w-4" />
              </IconButton>
            </div>
          </div>
        )}
      </div>

      <Modal open={!!editing} onClose={() => setEditing(null)} title={editing ? `Edit ${fullName(editing)}` : ''} description="Update profile details or reassign the role." size="lg">
        {editing && (
          <UserForm
            key={editing.id}
            user={editing}
            onCancel={() => setEditing(null)}
            onSubmit={(input) => updateUser(editing.id, input)}
            onSaved={(input) => {
              const roleChanged = input.roleId !== editing.roleId
              toast.success(
                'User updated',
                roleChanged ? `${input.firstName} ${input.lastName} is now ${getRole(input.roleId)?.name}.` : `Changes to ${input.firstName} ${input.lastName} were saved.`,
              )
              setEditing(null)
            }}
          />
        )}
        {/* Read the live record so the password status updates after saving. */}
        {editing && users.find((u) => u.id === editing.id) && <PasswordSection user={users.find((u) => u.id === editing.id)!} />}
      </Modal>

      <ConfirmDialog
        open={!!deleting}
        title="Delete user?"
        message={deleting ? `${fullName(deleting)} (${deleting.email}) will permanently lose access to the RCM platform. This action cannot be undone. Consider deactivating instead to preserve the audit trail.` : ''}
        confirmLabel="Delete user"
        onConfirm={handleDelete}
        onCancel={() => setDeleting(null)}
      />
    </>
  )
}

interface SortHeaderProps {
  label: string
  sortKey: SortKey
  sort: { key: SortKey; dir: SortDir }
  onSort: (key: SortKey) => void
  className?: string
}

function SortHeader({ label, sortKey, sort, onSort, className }: SortHeaderProps) {
  const active = sort.key === sortKey
  const Icon = !active ? ArrowUpDown : sort.dir === 'asc' ? ArrowUp : ArrowDown
  return (
    <th scope="col" aria-sort={active ? (sort.dir === 'asc' ? 'ascending' : 'descending') : 'none'} className={cn('px-4 py-3 text-left', className)}>
      <button
        type="button"
        onClick={() => onSort(sortKey)}
        className={cn('inline-flex items-center gap-1 text-xs font-semibold tracking-wide uppercase hover:text-slate-900', active ? 'text-slate-900' : 'text-slate-500')}
      >
        {label}
        <Icon className={cn('h-3.5 w-3.5', !active && 'text-slate-300')} aria-hidden />
      </button>
    </th>
  )
}

interface IconButtonProps {
  label: string
  onClick: () => void
  disabled?: boolean
  disabledReason?: string
  danger?: boolean
  children: ReactNode
}

function IconButton({ label, onClick, disabled, disabledReason, danger, children }: IconButtonProps) {
  return (
    <button
      type="button"
      aria-label={label}
      title={disabled && disabledReason ? disabledReason : label}
      onClick={onClick}
      disabled={disabled}
      className={cn(
        'rounded-md p-1.5 text-slate-500 transition-colors disabled:cursor-not-allowed disabled:opacity-40',
        danger ? 'enabled:hover:bg-red-50 enabled:hover:text-red-600' : 'enabled:hover:bg-slate-100 enabled:hover:text-slate-900',
      )}
    >
      {children}
    </button>
  )
}

const MAX_CLIENT_CHIPS = 2

function ClientScope({ allClients, codes, nameOf }: { allClients: boolean; codes: string[]; nameOf: (code: string) => string }) {
  if (allClients) {
    return (
      <span className="inline-flex items-center gap-1 whitespace-nowrap rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-700">
        <Globe2 className="h-3 w-3" aria-hidden /> All clients
      </span>
    )
  }
  if (codes.length === 0) return <span className="text-xs font-medium text-red-700">No clients</span>
  const shown = codes.slice(0, MAX_CLIENT_CHIPS)
  const rest = codes.slice(MAX_CLIENT_CHIPS)
  return (
    <span className="flex flex-wrap gap-1">
      {shown.map((code) => (
        <span key={code} title={nameOf(code)} className="rounded bg-white px-1.5 py-0.5 font-mono text-[11px] font-medium text-slate-700 ring-1 ring-slate-200 ring-inset">
          {code}
        </span>
      ))}
      {rest.length > 0 && (
        <span title={rest.map(nameOf).join(', ')} className="rounded px-1 py-0.5 text-[11px] font-medium text-slate-500">
          +{rest.length}
        </span>
      )}
    </span>
  )
}
