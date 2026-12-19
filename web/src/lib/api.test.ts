import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api, ApiError, onUnauthorized, query, refreshSession, setAccessToken } from './api';

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const tokens = { accessToken: 'fresh', tokenType: 'Bearer', expiresIn: 900, user: { id: 1, email: 'a@b', fullName: 'A', role: 'STAFF' } };

describe('api client', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock);
    setAccessToken('stale');
  });

  afterEach(() => {
    fetchMock.mockReset();
    vi.unstubAllGlobals();
  });

  it('sends the bearer token and parses JSON', async () => {
    fetchMock.mockResolvedValueOnce(json(200, { ok: true }));
    await expect(api('/api/x')).resolves.toEqual({ ok: true });
    const init = fetchMock.mock.calls[0][1]!;
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer stale');
  });

  it('refreshes once on 401 and retries with the new token', async () => {
    fetchMock
      .mockResolvedValueOnce(json(401, {}))
      .mockResolvedValueOnce(json(200, tokens))
      .mockResolvedValueOnce(json(200, { n: 1 }));
    await expect(api('/api/products')).resolves.toEqual({ n: 1 });
    expect(fetchMock.mock.calls.map((c) => c[0])).toEqual(['/api/products', '/api/auth/refresh', '/api/products']);
    expect((fetchMock.mock.calls[2][1]!.headers as Record<string, string>).Authorization).toBe('Bearer fresh');
  });

  it('reports a lost session when the refresh fails', async () => {
    const lost = vi.fn();
    onUnauthorized(lost);
    fetchMock.mockResolvedValueOnce(json(401, {})).mockResolvedValueOnce(json(401, {}));
    await expect(api('/api/products')).rejects.toMatchObject({ status: 401 });
    expect(lost).toHaveBeenCalledOnce();
  });

  it('shares one refresh between concurrent callers so a rotated token is never replayed', async () => {
    fetchMock.mockResolvedValue(json(200, tokens));
    const [a, b] = await Promise.all([refreshSession(), refreshSession()]);
    expect(a).toEqual(tokens);
    expect(b).toBe(a);
    expect(fetchMock).toHaveBeenCalledOnce();
  });

  it('turns problem details into an ApiError with field errors', async () => {
    fetchMock.mockResolvedValueOnce(
      json(400, { detail: 'Request has invalid fields.', code: 'validation_failed', errors: [{ field: 'sku', message: 'must not be blank' }] }),
    );
    const error = await api('/api/products', { method: 'POST', body: {} }).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 400, code: 'validation_failed', message: 'Request has invalid fields.' });
    expect((error as ApiError).errors).toHaveLength(1);
  });

  it('builds query strings without empty values', () => {
    expect(query({ q: 'ms sheet', page: 0, lowStock: undefined, categoryId: '' })).toBe('?q=ms+sheet&page=0');
    expect(query({})).toBe('');
  });
});
