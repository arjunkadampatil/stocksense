import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, onUnauthorized, refreshSession, setAccessToken } from './api';
import type { Role, TokenResponse, User } from './types';

interface AuthValue {
  user: User | null;
  ready: boolean;
  login: (email: string, password: string) => Promise<User>;
  logout: () => Promise<void>;
  can: (...roles: Role[]) => boolean;
}

const AuthContext = createContext<AuthValue | null>(null);

export const DEMO_PASSWORD = 'Demo@1234';
export const DEMO_ACCOUNTS: { role: Role; email: string; name: string; summary: string }[] = [
  { role: 'ADMIN', email: 'admin@stocksense.demo', name: 'Ritu Verma', summary: 'Everything, plus archiving, warehouses and the audit log' },
  { role: 'MANAGER', email: 'manager@stocksense.demo', name: 'Neha Gupta', summary: 'Products, purchase and sales orders, stock adjustments, CSV import' },
  { role: 'STAFF', email: 'staff@stocksense.demo', name: 'Ravi Yadav', summary: 'Records stock in, out and transfers; receives and ships orders' },
];

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    onUnauthorized(() => {
      setAccessToken(null);
      setUser(null);
    });
    // A refresh cookie from an earlier visit restores the session without asking for the password again.
    refreshSession().then((t) => {
      setUser(t?.user ?? null);
      setReady(true);
    });
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    const t = await api<TokenResponse>('/api/auth/login', { method: 'POST', body: { email, password } });
    setAccessToken(t.accessToken);
    setUser(t.user);
    return t.user;
  }, []);

  const logout = useCallback(async () => {
    try {
      await api('/api/auth/logout', { method: 'POST' });
    } finally {
      setAccessToken(null);
      setUser(null);
    }
  }, []);

  const value = useMemo<AuthValue>(
    () => ({ user, ready, login, logout, can: (...roles) => !!user && roles.includes(user.role) }),
    [user, ready, login, logout],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
