import { AlertTriangle, CheckCircle2, Info, X, XCircle } from 'lucide-react'
import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { cn } from '../lib/format'

type ToastVariant = 'success' | 'error' | 'warning' | 'info'

interface Toast {
  id: string
  variant: ToastVariant
  title: string
  message?: string
}

interface ToastContextValue {
  notify: (variant: ToastVariant, title: string, message?: string) => void
  success: (title: string, message?: string) => void
  error: (title: string, message?: string) => void
}

const ToastContext = createContext<ToastContextValue | null>(null)

const DURATION_MS = 4500

const VARIANTS: Record<ToastVariant, { icon: typeof Info; accent: string; iconColor: string }> = {
  success: { icon: CheckCircle2, accent: 'border-l-emerald-500', iconColor: 'text-emerald-600' },
  error: { icon: XCircle, accent: 'border-l-red-500', iconColor: 'text-red-600' },
  warning: { icon: AlertTriangle, accent: 'border-l-amber-500', iconColor: 'text-amber-600' },
  info: { icon: Info, accent: 'border-l-sky-500', iconColor: 'text-sky-600' },
}

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([])

  const dismiss = useCallback((id: string) => setToasts((t) => t.filter((x) => x.id !== id)), [])

  const notify = useCallback((variant: ToastVariant, title: string, message?: string) => {
    setToasts((t) => [...t.slice(-3), { id: crypto.randomUUID(), variant, title, message }])
  }, [])

  const value = useMemo<ToastContextValue>(
    () => ({
      notify,
      success: (title, message) => notify('success', title, message),
      error: (title, message) => notify('error', title, message),
    }),
    [notify],
  )

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div
        aria-live="polite"
        className="pointer-events-none fixed inset-x-4 bottom-4 z-[60] flex flex-col items-stretch gap-2 sm:inset-x-auto sm:left-6 sm:w-96 lg:left-[17.5rem] lg:bottom-6"
      >
        {toasts.map((t) => (
          <ToastItem key={t.id} toast={t} onDismiss={dismiss} />
        ))}
      </div>
    </ToastContext.Provider>
  )
}

function ToastItem({ toast, onDismiss }: { toast: Toast; onDismiss: (id: string) => void }) {
  const { icon: Icon, accent, iconColor } = VARIANTS[toast.variant]
  const timer = useRef<number | undefined>(undefined)

  const start = useCallback(() => {
    timer.current = window.setTimeout(() => onDismiss(toast.id), DURATION_MS)
  }, [onDismiss, toast.id])
  const stop = () => window.clearTimeout(timer.current)

  useEffect(() => {
    start()
    return () => window.clearTimeout(timer.current)
  }, [start])

  return (
    <div
      role={toast.variant === 'error' ? 'alert' : 'status'}
      onMouseEnter={stop}
      onMouseLeave={start}
      className={cn(
        'animate-toast-in pointer-events-auto flex w-full max-w-sm items-start gap-3 rounded-lg border border-l-4 border-slate-200 bg-white p-4 shadow-lg',
        accent,
      )}
    >
      <Icon className={cn('mt-0.5 h-5 w-5 shrink-0', iconColor)} aria-hidden />
      <div className="min-w-0 flex-1">
        <p className="text-sm font-semibold text-slate-900">{toast.title}</p>
        {toast.message && <p className="mt-0.5 text-sm text-slate-600">{toast.message}</p>}
      </div>
      <button
        type="button"
        onClick={() => onDismiss(toast.id)}
        className="rounded p-0.5 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
        aria-label="Dismiss notification"
      >
        <X className="h-4 w-4" />
      </button>
    </div>
  )
}

// oxlint-disable-next-line react/only-export-components -- hook is colocated with its provider
export function useToast(): ToastContextValue {
  const ctx = useContext(ToastContext)
  if (!ctx) throw new Error('useToast must be used within <ToastProvider>')
  return ctx
}
