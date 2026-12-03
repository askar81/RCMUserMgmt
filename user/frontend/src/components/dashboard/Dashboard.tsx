import { KeyRound, MonitorSmartphone, ShieldCheck, Users } from 'lucide-react'
import { useApp } from '../../context/AppContext'
import { cn } from '../../lib/format'
import { ROLE_STYLES } from '../../lib/roleStyles'
import { PageHeader } from '../ui/PageHeader'
import { ActivityLog } from './ActivityLog'
import { StatCard } from './StatCard'

export function Dashboard() {
  const { users, roles, permissions, activity, currentUser, currentRole } = useApp()

  const activeUsers = users.filter((u) => u.status === 'Active').length
  const sessions = users.filter((u) => u.status === 'Active' && u.online).length
  const customized = roles.filter((r) => !r.locked).length

  const distribution = roles.map((role) => ({
    role,
    total: users.filter((u) => u.roleId === role.id).length,
    active: users.filter((u) => u.roleId === role.id && u.status === 'Active').length,
  }))
  const maxCount = Math.max(1, ...distribution.map((d) => d.total))

  return (
    <>
      <PageHeader title={`Welcome back, ${currentUser.firstName}`} description="Identity and access overview for your revenue cycle team." />

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard label="Total Users" value={users.length} detail={`${activeUsers} active · ${users.length - activeUsers} inactive`} icon={Users} />
        <StatCard label="Active Sessions" value={sessions} detail="Users currently signed in" icon={MonitorSmartphone} />
        <StatCard label="Roles Configured" value={roles.length} detail={`${customized} configurable · ${roles.length - customized} system-locked`} icon={ShieldCheck} />
        <StatCard label="Permissions Defined" value={permissions.length} detail="Granular RCM capabilities" icon={KeyRound} />
      </div>

      <div className="mt-6 grid grid-cols-1 gap-6 xl:grid-cols-3">
        <div className="xl:col-span-2">
          <ActivityLog entries={activity} />
        </div>

        <div className="space-y-6">
          <section className="card p-5">
            <h2 className="text-sm font-semibold text-slate-900">Users by role</h2>
            <p className="text-xs text-slate-500">Total accounts per role (active in parentheses)</p>
            <ul className="mt-4 space-y-3">
              {distribution.map(({ role, total, active }) => (
                <li key={role.id} title={`${role.name}: ${total} users, ${active} active`}>
                  <div className="flex items-baseline justify-between gap-2 text-sm">
                    <span className="truncate text-slate-700">{role.name}</span>
                    <span className="shrink-0 font-medium text-slate-900 tabular-nums">
                      {total} <span className="font-normal text-slate-500">({active})</span>
                    </span>
                  </div>
                  <div className="mt-1.5 h-2 rounded-full bg-slate-100">
                    <div
                      className={cn('h-2 rounded-full transition-all', ROLE_STYLES[role.color].bar)}
                      style={{ width: total === 0 ? 0 : `${Math.max(4, (total / maxCount) * 100)}%` }}
                    />
                  </div>
                </li>
              ))}
            </ul>
          </section>

          <section className="card p-5">
            <h2 className="text-sm font-semibold text-slate-900">Your access</h2>
            <p className="text-xs text-slate-500">
              Signed in as <span className="font-medium text-slate-700">{currentRole?.name ?? 'No role'}</span>
            </p>
            <p className="mt-3 text-3xl font-semibold text-slate-900 tabular-nums">
              {currentRole?.permissions.length ?? 0}
              <span className="text-base font-normal text-slate-500"> / {permissions.length} permissions</span>
            </p>
            <p className="mt-2 text-sm text-slate-600">{currentRole?.description}</p>
          </section>
        </div>
      </div>
    </>
  )
}
