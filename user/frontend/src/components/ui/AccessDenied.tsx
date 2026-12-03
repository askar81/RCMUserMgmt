import { ShieldOff } from 'lucide-react'

export function AccessDenied({ permission }: { permission: string }) {
  return (
    <div className="mx-auto flex max-w-md flex-col items-center rounded-xl border border-dashed border-slate-300 bg-white px-6 py-16 text-center">
      <span className="flex h-12 w-12 items-center justify-center rounded-full bg-red-50">
        <ShieldOff className="h-6 w-6 text-red-600" />
      </span>
      <h2 className="mt-4 text-lg font-semibold text-slate-900">Access restricted</h2>
      <p className="mt-1 text-sm text-slate-600">
        Your role does not include the <span className="font-medium text-slate-800">{permission}</span> permission. Contact a system
        administrator to request access.
      </p>
    </div>
  )
}
