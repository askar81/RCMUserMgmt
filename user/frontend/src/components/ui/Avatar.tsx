import { cn, initials } from '../../lib/format'

const TONES = [
  'bg-sky-100 text-sky-800',
  'bg-indigo-100 text-indigo-800',
  'bg-teal-100 text-teal-800',
  'bg-rose-100 text-rose-800',
  'bg-amber-100 text-amber-800',
  'bg-slate-200 text-slate-800',
]

interface AvatarProps {
  firstName: string
  lastName: string
  size?: 'sm' | 'md'
  online?: boolean
}

export function Avatar({ firstName, lastName, size = 'md', online }: AvatarProps) {
  const tone = TONES[(firstName.charCodeAt(0) + lastName.charCodeAt(0)) % TONES.length]
  return (
    <span className="relative inline-flex shrink-0">
      <span className={cn('inline-flex items-center justify-center rounded-full font-semibold', tone, size === 'sm' ? 'h-8 w-8 text-xs' : 'h-9 w-9 text-sm')}>
        {initials(firstName, lastName)}
      </span>
      {online && (
        <span className="absolute -right-0.5 -bottom-0.5 h-3 w-3 rounded-full border-2 border-white bg-emerald-500" title="Active session" />
      )}
    </span>
  )
}
