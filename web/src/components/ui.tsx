import { createContext, useCallback, useContext, useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import type { ApiError } from '../lib/api';
import { titleCase } from '../lib/format';

export function PageHeader({ title, description, actions, back }: {
  title: ReactNode;
  description?: ReactNode;
  actions?: ReactNode;
  back?: { to: string; label: string };
}) {
  return (
    <div className="mb-5 flex flex-col gap-3 sm:mb-6 sm:flex-row sm:items-end sm:justify-between">
      <div className="min-w-0">
        {back && (
          <Link to={back.to} className="link mb-1 inline-block text-sm">
            ← {back.label}
          </Link>
        )}
        <h1 className="text-2xl font-bold tracking-tight break-words sm:text-[1.7rem]">{title}</h1>
        {description && <p className="muted mt-1 text-sm">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}

export function StatTile({ label, value, hint, to, tone = 'default' }: {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
  to?: string;
  tone?: 'default' | 'warn';
}) {
  const body = (
    <>
      <p className="muted text-xs font-semibold tracking-wide uppercase">{label}</p>
      <p className={`num mt-1.5 font-display text-2xl font-bold ${tone === 'warn' ? 'text-amber-700 dark:text-amber-300' : 'text-slate-900 dark:text-white'}`}>
        {value}
      </p>
      {hint && <p className="muted mt-0.5 text-xs">{hint}</p>}
    </>
  );
  return to ? (
    <Link to={to} className="card block transition-colors hover:border-primary/50 dark:hover:border-indigo-400/50">
      {body}
    </Link>
  ) : (
    <div className="card">{body}</div>
  );
}

const TONES = {
  slate: 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300',
  indigo: 'bg-indigo-50 text-indigo-700 dark:bg-indigo-500/15 dark:text-indigo-300',
  cyan: 'bg-cyan-50 text-cyan-800 dark:bg-cyan-500/15 dark:text-cyan-300',
  green: 'bg-emerald-50 text-emerald-800 dark:bg-emerald-500/15 dark:text-emerald-300',
  amber: 'bg-amber-50 text-amber-800 dark:bg-amber-500/15 dark:text-amber-300',
  red: 'bg-red-50 text-red-700 dark:bg-red-500/15 dark:text-red-300',
} as const;

const STATUS_TONE: Record<string, keyof typeof TONES> = {
  DRAFT: 'slate',
  ORDERED: 'indigo',
  RESERVED: 'indigo',
  RECEIVED: 'green',
  SHIPPED: 'green',
  CANCELLED: 'red',
  IN: 'green',
  OUT: 'cyan',
  TRANSFER: 'indigo',
  ADJUSTMENT: 'amber',
  ADMIN: 'red',
  MANAGER: 'indigo',
  STAFF: 'cyan',
};

export function Badge({ children, tone = 'slate' }: { children: ReactNode; tone?: keyof typeof TONES }) {
  return <span className={`chip ${TONES[tone]}`}>{children}</span>;
}

export function StatusBadge({ status }: { status: string }) {
  return <Badge tone={STATUS_TONE[status] ?? 'slate'}>{titleCase(status)}</Badge>;
}

export function LowStockBadge() {
  return (
    <Badge tone="amber">
      <svg aria-hidden="true" viewBox="0 0 16 16" className="h-3 w-3" fill="currentColor">
        <path d="M8 1.5 15 14H1L8 1.5Zm-.75 4.75v4h1.5v-4h-1.5Zm0 5.25v1.5h1.5v-1.5h-1.5Z" />
      </svg>
      Low stock
    </Badge>
  );
}

export function Pagination({ page, totalPages, total, onChange, label = 'items' }: {
  page: number;
  totalPages: number;
  total: number;
  onChange: (page: number) => void;
  label?: string;
}) {
  if (total === 0) return null;
  return (
    <nav aria-label="Pagination" className="mt-4 flex items-center justify-between gap-3 text-sm">
      <p className="muted">
        {total.toLocaleString('en-IN')} {label} · page {page + 1} of {Math.max(totalPages, 1)}
      </p>
      <div className="flex gap-2">
        <button type="button" className="btn btn-ghost" disabled={page <= 0} onClick={() => onChange(page - 1)}>
          Previous
        </button>
        <button type="button" className="btn btn-ghost" disabled={page + 1 >= totalPages} onClick={() => onChange(page + 1)}>
          Next
        </button>
      </div>
    </nav>
  );
}

export function ErrorState({ error, onRetry }: { error: ApiError; onRetry?: () => void }) {
  return (
    <div role="alert" className="rounded-card border border-red-200 bg-red-50 p-4 text-sm text-red-800 dark:border-red-900 dark:bg-red-950/50 dark:text-red-200">
      <p className="font-semibold">{error.status === 404 ? 'Not found' : 'Something went wrong'}</p>
      <p className="mt-1">{error.message}</p>
      {onRetry && (
        <button type="button" className="btn btn-ghost mt-3" onClick={onRetry}>
          Try again
        </button>
      )}
    </div>
  );
}

export function FormError({ error }: { error?: ApiError | null }) {
  if (!error) return null;
  return (
    <div role="alert" className="rounded-card border border-red-200 bg-red-50 p-3 text-sm text-red-800 dark:border-red-900 dark:bg-red-950/50 dark:text-red-200">
      <p>{error.message}</p>
      {error.errors.length > 0 && (
        <ul className="mt-1.5 list-disc space-y-0.5 pl-5">
          {error.errors.slice(0, 12).map((e, i) => (
            <li key={i}>
              {e.line !== undefined ? `Line ${e.line}: ` : e.field ? `${e.field}: ` : ''}
              {e.message}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

export function EmptyState({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="px-4 py-10 text-center">
      <p className="font-display font-semibold text-slate-900 dark:text-white">{title}</p>
      {children && <div className="muted mt-1 text-sm">{children}</div>}
    </div>
  );
}

/** Placeholder rows with the same height as real ones, so the page does not jump when data arrives. */
export function SkeletonRows({ rows = 8, cols = 5 }: { rows?: number; cols?: number }) {
  return (
    <tbody aria-hidden="true">
      {Array.from({ length: rows }, (_, r) => (
        <tr key={r}>
          {Array.from({ length: cols }, (_, c) => (
            <td key={c}>
              <div className="h-5 animate-pulse rounded bg-slate-100 dark:bg-slate-800" />
            </td>
          ))}
        </tr>
      ))}
    </tbody>
  );
}

export function Field({ label, htmlFor, hint, children }: { label: string; htmlFor: string; hint?: ReactNode; children: ReactNode }) {
  return (
    <div className="space-y-1.5">
      <label htmlFor={htmlFor} className="block">
        {label}
      </label>
      {children}
      {hint && <p className="muted text-xs">{hint}</p>}
    </div>
  );
}

interface Toast {
  id: number;
  text: string;
  tone: 'ok' | 'error';
}

const ToastContext = createContext<(text: string, tone?: Toast['tone']) => void>(() => {});

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([]);
  const push = useCallback((text: string, tone: Toast['tone'] = 'ok') => {
    const id = Date.now() + Math.random();
    setToasts((t) => [...t, { id, text, tone }]);
    setTimeout(() => setToasts((t) => t.filter((x) => x.id !== id)), 4500);
  }, []);
  return (
    <ToastContext.Provider value={push}>
      {children}
      <div aria-live="polite" className="pointer-events-none fixed inset-x-3 bottom-3 z-50 flex flex-col items-center gap-2 sm:inset-x-auto sm:right-4 sm:bottom-4 sm:items-end">
        {toasts.map((t) => (
          <div
            key={t.id}
            role="status"
            className={`pointer-events-auto max-w-sm rounded-card px-4 py-3 text-sm font-medium shadow-lg ${
              t.tone === 'ok' ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900' : 'bg-red-700 text-white'
            }`}
          >
            {t.text}
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  );
}

export function useToast() {
  return useContext(ToastContext);
}
