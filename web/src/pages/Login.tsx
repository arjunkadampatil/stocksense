import { useEffect, useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router';
import { Logo } from '../components/Layout';
import { FormError, StatusBadge } from '../components/ui';
import { ApiError } from '../lib/api';
import { DEMO_ACCOUNTS, DEMO_PASSWORD, useAuth } from '../lib/auth';

export default function Login() {
  const { user, login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from ?? '/';
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState<string | null>(null);
  const [slow, setSlow] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  useEffect(() => {
    if (!busy) return;
    const t = setTimeout(() => setSlow(true), 3000);
    return () => {
      clearTimeout(t);
      setSlow(false);
    };
  }, [busy]);

  if (user) return <Navigate to={from} replace />;

  const signIn = async (e: string, p: string, who: string) => {
    setBusy(who);
    setError(null);
    try {
      await login(e, p);
      navigate(from, { replace: true });
    } catch (err) {
      setError(err instanceof ApiError ? err : new ApiError(0, { detail: 'Could not reach the server. Try again.' }));
    } finally {
      setBusy(null);
    }
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    signIn(email, password, 'form');
  };

  return (
    <main id="main" className="grid min-h-screen lg:grid-cols-2">
      <section className="hidden flex-col justify-between bg-gradient-to-br from-indigo-700 via-indigo-600 to-cyan-600 p-12 text-white lg:flex">
        <span className="rounded-card bg-white/95 px-3 py-2 self-start">
          <Logo />
        </span>
        <div className="max-w-md">
          <h2 className="font-display text-3xl leading-tight font-bold text-white">Know what is on the shelf, in every store, right now.</h2>
          <p className="mt-4 text-indigo-50">
            Built for small fabrication shops that track steel, fasteners and consumables in spreadsheets: an append-only stock ledger,
            purchase and sales orders that move stock for you, and alerts before you run out.
          </p>
        </div>
        <p className="text-sm text-indigo-100">Demo data: a fictional shop in Kanpur with three stores and 90 days of history.</p>
      </section>

      <section className="flex items-center justify-center px-4 py-10 sm:px-8">
        <div className="w-full max-w-md">
          <div className="mb-8 lg:hidden">
            <Logo />
          </div>
          <h1 className="text-2xl font-bold">Sign in</h1>
          <p className="muted mt-1 text-sm">Try it with a demo account; each role sees what that job needs.</p>

          <ul className="mt-6 space-y-2">
            {DEMO_ACCOUNTS.map((a) => (
              <li key={a.role}>
                <button
                  type="button"
                  disabled={!!busy}
                  onClick={() => signIn(a.email, DEMO_PASSWORD, a.role)}
                  className="card flex w-full items-center gap-3 p-3 text-left transition-colors hover:border-primary/60 disabled:opacity-60 sm:p-4 dark:hover:border-indigo-400/60"
                >
                  <span className="min-w-0 flex-1">
                    <span className="flex items-center gap-2">
                      <span className="font-semibold text-slate-900 dark:text-white">Sign in as {a.role.toLowerCase()}</span>
                      <StatusBadge status={a.role} />
                    </span>
                    <span className="muted mt-0.5 block text-xs">{a.summary}</span>
                  </span>
                  <span aria-hidden="true" className="text-primary dark:text-indigo-300">
                    {busy === a.role ? '…' : '→'}
                  </span>
                </button>
              </li>
            ))}
          </ul>

          {slow && (
            <p role="status" className="mt-4 rounded-card bg-amber-50 px-3 py-2 text-sm text-amber-900 dark:bg-amber-500/15 dark:text-amber-200">
              Waking the server up. The free hosting tier sleeps when idle, so the first sign-in can take up to a minute.
            </p>
          )}

          <div className="my-6 flex items-center gap-3 text-xs text-slate-500 dark:text-slate-400">
            <span className="h-px flex-1 bg-slate-200 dark:bg-slate-800" />
            or with email
            <span className="h-px flex-1 bg-slate-200 dark:bg-slate-800" />
          </div>

          <form onSubmit={submit} className="space-y-4">
            <div className="space-y-1.5">
              <label htmlFor="email">Email</label>
              <input id="email" type="email" autoComplete="username" required className="field" value={email} onChange={(e) => setEmail(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <label htmlFor="password">Password</label>
              <input id="password" type="password" autoComplete="current-password" required className="field" value={password} onChange={(e) => setPassword(e.target.value)} />
            </div>
            <FormError error={error} />
            <button type="submit" className="btn btn-primary w-full" disabled={!!busy}>
              {busy === 'form' ? 'Signing in…' : 'Sign in'}
            </button>
          </form>
          <p className="muted mt-4 text-xs">
            Demo accounts: admin@, manager@ or staff@stocksense.demo, password <code className="font-mono">{DEMO_PASSWORD}</code>.
          </p>
        </div>
      </section>
    </main>
  );
}
