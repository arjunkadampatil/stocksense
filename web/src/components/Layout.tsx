import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, NavLink, useLocation, useNavigate } from 'react-router';
import { useAuth } from '../lib/auth';
import { useApi } from '../lib/useApi';
import { Badge, StatusBadge } from './ui';

/** Dispatched on window after anything that can open or close alerts, so the badge stays current. */
export const ALERTS_CHANGED = 'stocksense:alerts-changed';

const ICONS: Record<string, ReactNode> = {
  overview: <path d="M3 13h8V3H3v10Zm0 8h8v-6H3v6Zm10 0h8V11h-8v10Zm0-18v6h8V3h-8Z" />,
  products: <path d="M12 2 3 6.5v11L12 22l9-4.5v-11L12 2Zm0 2.2 6.6 3.3L12 10.8 5.4 7.5 12 4.2ZM5 9.1l6 3v7.6l-6-3V9.1Zm8 10.6v-7.6l6-3v7.6l-6 3Z" />,
  movements: <path d="M7 7h11l-3-3 1.4-1.4L22.8 9l-6.4 6.4L15 14l3-3H7V7Zm10 10H6l3 3-1.4 1.4L1.2 15l6.4-6.4L9 10l-3 3h11v4Z" />,
  purchase: <path d="M7 4V2h10v2h4v18H3V4h4Zm0 2H5v14h14V6h-2v2H7V6Zm2-2v2h6V4H9Zm-1 7h8v2H8v-2Zm0 4h5v2H8v-2Z" />,
  sales: <path d="M3 4h2.2l2.6 10.4h10.4L20.4 7H8.1l-.5-2H23l-3.3 11.4H6.2L3.6 6H3V4Zm5 15.5a1.5 1.5 0 1 1 3 0 1.5 1.5 0 0 1-3 0Zm8 0a1.5 1.5 0 1 1 3 0 1.5 1.5 0 0 1-3 0Z" />,
  alerts: <path d="M12 22a2.5 2.5 0 0 0 2.5-2.5h-5A2.5 2.5 0 0 0 12 22Zm7-6V11a7 7 0 0 0-5.5-6.8V3a1.5 1.5 0 0 0-3 0v1.2A7 7 0 0 0 5 11v5l-2 2v1h18v-1l-2-2Z" />,
  audit: <path d="M5 3h10l4 4v14H5V3Zm2 2v14h10V8h-3V5H7Zm2 6h6v2H9v-2Zm0 4h6v2H9v-2Z" />,
};

function Icon({ name }: { name: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" className="h-5 w-5 shrink-0" fill="currentColor">
      {ICONS[name]}
    </svg>
  );
}

function ThemeToggle() {
  const [dark, setDark] = useState(() => document.documentElement.classList.contains('dark'));
  useEffect(() => {
    document.documentElement.classList.toggle('dark', dark);
  }, [dark]);
  return (
    <button
      type="button"
      onClick={() => {
        localStorage.setItem('theme', dark ? 'light' : 'dark');
        setDark(!dark);
      }}
      className="btn btn-ghost h-10 w-10 shrink-0 px-0"
      aria-label={dark ? 'Switch to light mode' : 'Switch to dark mode'}
    >
      <svg aria-hidden="true" viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        {dark ? (
          <>
            <circle cx="12" cy="12" r="4" />
            <path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" />
          </>
        ) : (
          <path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z" />
        )}
      </svg>
    </button>
  );
}

export function Logo({ compact = false }: { compact?: boolean }) {
  return (
    <span className="flex items-center gap-2">
      <img src="/favicon.svg" alt="" width="28" height="28" />
      <span className={`font-display text-lg font-extrabold tracking-tight ${compact ? 'hidden min-[420px]:inline' : ''}`}>
        <span className="text-primary dark:text-indigo-300">Stock</span>
        <span className="text-accent-ink dark:text-cyan-300">Sense</span>
      </span>
    </span>
  );
}

function Nav({ alerts, onNavigate }: { alerts: number; onNavigate?: () => void }) {
  const { can } = useAuth();
  const items = [
    { to: '/', label: 'Overview', icon: 'overview', end: true },
    { to: '/products', label: 'Products', icon: 'products' },
    { to: '/movements', label: 'Stock ledger', icon: 'movements' },
    { to: '/purchase-orders', label: 'Purchase orders', icon: 'purchase' },
    { to: '/sales-orders', label: 'Sales orders', icon: 'sales' },
    { to: '/alerts', label: 'Alerts', icon: 'alerts', badge: alerts },
    ...(can('ADMIN') ? [{ to: '/audit', label: 'Audit log', icon: 'audit' }] : []),
  ];
  return (
    <ul className="space-y-1">
      {items.map((n) => (
        <li key={n.to}>
          <NavLink
            to={n.to}
            end={n.end}
            onClick={onNavigate}
            className={({ isActive }) =>
              `flex min-h-10 items-center gap-3 rounded-card px-3 py-2 text-sm font-medium ${
                isActive
                  ? 'bg-primary-soft text-primary dark:bg-indigo-500/15 dark:text-indigo-300'
                  : 'text-slate-700 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800'
              }`
            }
          >
            <Icon name={n.icon} />
            <span className="flex-1">{n.label}</span>
            {!!n.badge && (
              <span className="chip bg-amber-100 text-amber-900 dark:bg-amber-500/20 dark:text-amber-200" aria-label={`${n.badge} open`}>
                {n.badge}
              </span>
            )}
          </NavLink>
        </li>
      ))}
    </ul>
  );
}

function UserCard() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  if (!user) return null;
  return (
    <div className="flex items-center gap-3 rounded-card border border-slate-200 p-3 dark:border-slate-800">
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-semibold text-slate-900 dark:text-white">{user.fullName}</p>
        <p className="mt-0.5">
          <StatusBadge status={user.role} />
        </p>
      </div>
      <button
        type="button"
        className="btn btn-ghost px-3"
        onClick={async () => {
          await logout();
          navigate('/login');
        }}
      >
        Sign out
      </button>
    </div>
  );
}

export default function Layout({ children }: { children: ReactNode }) {
  const { pathname } = useLocation();
  const [open, setOpen] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const { data: count, reload } = useApi<{ open: number }>('/api/alerts/count');
  const alerts = count?.open ?? 0;

  useEffect(() => {
    window.scrollTo(0, 0);
    reload();
  }, [pathname, reload]);

  useEffect(() => {
    window.addEventListener(ALERTS_CHANGED, reload);
    return () => window.removeEventListener(ALERTS_CHANGED, reload);
  }, [reload]);

  useEffect(() => {
    const d = dialog.current;
    if (!d) return;
    if (open && !d.open) d.showModal();
    if (!open && d.open) d.close();
  }, [open]);

  return (
    <div className="min-h-screen lg:grid lg:grid-cols-[16rem_1fr]">
      <a href="#main" className="btn btn-primary sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:z-50">
        Skip to content
      </a>

      <aside className="sticky top-0 hidden h-screen flex-col gap-6 border-r border-slate-200 bg-white px-4 py-5 lg:flex dark:border-slate-800 dark:bg-slate-900">
        <Link to="/" aria-label="StockSense overview">
          <Logo />
        </Link>
        <nav aria-label="Main" className="flex-1 overflow-y-auto">
          <Nav alerts={alerts} />
        </nav>
        <UserCard />
      </aside>

      <dialog
        ref={dialog}
        aria-label="Menu"
        onClose={() => setOpen(false)}
        onClick={(e) => e.target === dialog.current && setOpen(false)}
        className="m-0 h-full max-h-none w-72 max-w-[85vw] bg-white p-0 backdrop:bg-slate-950/50 dark:bg-slate-900"
      >
        <div className="flex h-full flex-col gap-6 px-4 py-5">
          <div className="flex items-center justify-between">
            <Logo />
            <button type="button" className="btn btn-ghost h-10 w-10 px-0" onClick={() => setOpen(false)} aria-label="Close menu">
              ✕
            </button>
          </div>
          <nav aria-label="Main" className="flex-1 overflow-y-auto">
            <Nav alerts={alerts} onNavigate={() => setOpen(false)} />
          </nav>
          <UserCard />
        </div>
      </dialog>

      <div className="min-w-0">
        <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/90 backdrop-blur dark:border-slate-800 dark:bg-slate-900/90">
          <div className="flex items-center gap-2 px-3 py-2.5 sm:px-6">
            <button type="button" className="btn btn-ghost h-10 w-10 px-0 lg:hidden" onClick={() => setOpen(true)} aria-label="Open menu" aria-expanded={open}>
              <svg aria-hidden="true" viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
                <path d="M4 6h16M4 12h16M4 18h16" />
              </svg>
            </button>
            <Link to="/" className="lg:hidden" aria-label="StockSense overview">
              <Logo compact />
            </Link>
            <div className="flex-1" />
            {alerts > 0 && (
              <Link to="/alerts" className="hidden sm:inline-flex">
                <Badge tone="amber">{alerts} alerts</Badge>
              </Link>
            )}
            <Link to="/movements/new" className="btn btn-primary px-3 sm:px-4">
              <span aria-hidden="true">+</span>
              <span className="hidden sm:inline">Record movement</span>
              <span className="sm:hidden">Movement</span>
            </Link>
            <ThemeToggle />
          </div>
        </header>
        <main id="main" className="mx-auto max-w-7xl px-3 py-5 sm:px-6 sm:py-8">
          {children}
        </main>
      </div>
    </div>
  );
}
