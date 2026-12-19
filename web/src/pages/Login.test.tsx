import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../lib/auth';
import Login from './Login';

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

function renderLogin() {
  return render(
    <MemoryRouter initialEntries={['/login']}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<Login />} />
          <Route path="/" element={<p>Overview page</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('Login', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('signs in with one click on a demo role', async () => {
    const fetchMock = vi.fn<typeof fetch>((input) =>
      Promise.resolve(
        String(input).endsWith('/refresh')
          ? json(401, {})
          : json(200, { accessToken: 't', tokenType: 'Bearer', expiresIn: 900, user: { id: 2, email: 'manager@stocksense.demo', fullName: 'Neha Gupta', role: 'MANAGER' } }),
      ),
    );
    vi.stubGlobal('fetch', fetchMock);
    renderLogin();

    await userEvent.click(screen.getByRole('button', { name: /Sign in as manager/ }));

    expect(await screen.findByText('Overview page')).toBeInTheDocument();
    const login = fetchMock.mock.calls.find((c) => String(c[0]).endsWith('/login'))!;
    expect(JSON.parse(login[1]!.body as string)).toEqual({ email: 'manager@stocksense.demo', password: 'Demo@1234' });
  });

  it('shows the server message when the password is wrong', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn<typeof fetch>((input) =>
        Promise.resolve(String(input).endsWith('/refresh') ? json(401, {}) : json(401, { detail: 'Email or password is incorrect.' })),
      ),
    );
    renderLogin();

    await userEvent.type(screen.getByLabelText('Email'), 'someone@example.com');
    await userEvent.type(screen.getByLabelText('Password'), 'nope');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect.');
  });
});
