import { useState } from 'react';
import { Link } from 'react-router';
import { ALERTS_CHANGED } from '../components/Layout';
import { EmptyState, ErrorState, PageHeader, Pagination, StatusBadge, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { useAuth } from '../lib/auth';
import { dateTime } from '../lib/format';
import type { Alert, Page } from '../lib/types';
import { useApi } from '../lib/useApi';

export default function Alerts() {
  const { can } = useAuth();
  const toast = useToast();
  const [open, setOpen] = useState(true);
  const [page, setPage] = useState(0);
  const [scanning, setScanning] = useState(false);
  const { data, error, reload } = useApi<Page<Alert>>(`/api/alerts?open=${open}&page=${page}&size=20`);

  const changed = () => {
    reload();
    window.dispatchEvent(new Event(ALERTS_CHANGED));
  };

  const acknowledge = async (a: Alert) => {
    try {
      await api(`/api/alerts/${a.id}/acknowledge`, { method: 'POST' });
      toast(`Alert for ${a.sku ?? 'product'} acknowledged`);
      changed();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not acknowledge.', 'error');
    }
  };

  const scan = async () => {
    setScanning(true);
    try {
      const r = await api<{ opened: number; closed: number }>('/api/alerts/scan', { method: 'POST' });
      toast(`Scan done: ${r.opened} new, ${r.closed} resolved by restocking`);
      changed();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Scan failed.', 'error');
    } finally {
      setScanning(false);
    }
  };

  return (
    <>
      <PageHeader
        title="Alerts"
        description="Raised when a product's available stock falls to its reorder level. Checked every 15 minutes; managers and admins are emailed."
        actions={
          can('ADMIN', 'MANAGER') && (
            <button type="button" className="btn btn-ghost" onClick={scan} disabled={scanning}>
              {scanning ? 'Scanning…' : 'Scan now'}
            </button>
          )
        }
      />
      <div className="mb-4 flex gap-1.5" role="group" aria-label="Show">
        {[true, false].map((v) => (
          <button
            key={String(v)}
            type="button"
            aria-pressed={open === v}
            onClick={() => {
              setOpen(v);
              setPage(0);
            }}
            className={`rounded-full px-3 py-1.5 text-sm font-medium transition-colors ${
              open === v ? 'bg-primary text-white dark:bg-indigo-500' : 'bg-slate-100 text-slate-700 hover:bg-slate-200 dark:bg-slate-800 dark:text-slate-300 dark:hover:bg-slate-700'
            }`}
          >
            {v ? 'Open' : 'All, including closed'}
          </button>
        ))}
      </div>

      {error && <ErrorState error={error} onRetry={reload} />}
      {!data && !error && <p className="muted text-sm">Loading…</p>}
      {data && (
        <ul className="space-y-3">
          {data.content.map((a) => (
            <li key={a.id} className="card flex flex-col gap-3 sm:flex-row sm:items-center">
              <div className="min-w-0 flex-1">
                <p className="font-medium text-slate-900 dark:text-white">{a.message}</p>
                <p className="muted mt-0.5 text-xs">
                  Raised {dateTime(a.createdAt)}
                  {a.closedAt && ` · closed ${dateTime(a.closedAt)}${a.closedBy ? ` by ${a.closedBy}` : ''}`}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                {a.closeReason && <StatusBadge status={a.closeReason} />}
                {a.productId && (
                  <>
                    <Link to={`/products/${a.productId}`} className="btn btn-ghost">
                      View product
                    </Link>
                    {can('ADMIN', 'MANAGER') && !a.closedAt && (
                      <Link to={`/purchase-orders/new`} className="btn btn-ghost">
                        Reorder
                      </Link>
                    )}
                  </>
                )}
                {!a.closedAt && (
                  <button type="button" className="btn btn-primary" onClick={() => acknowledge(a)}>
                    Acknowledge
                  </button>
                )}
              </div>
            </li>
          ))}
        </ul>
      )}
      {data?.content.length === 0 && (
        <div className="card">
          <EmptyState title={open ? 'No open alerts' : 'No alerts yet'}>Everything is above its reorder level.</EmptyState>
        </div>
      )}
      {data && <Pagination page={data.page} totalPages={data.totalPages} total={data.totalElements} label="alerts" onChange={setPage} />}
    </>
  );
}
