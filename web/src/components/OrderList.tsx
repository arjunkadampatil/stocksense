import { useEffect, useState } from 'react';
import { Link } from 'react-router';
import { query } from '../lib/api';
import { useAuth } from '../lib/auth';
import { date, inr, titleCase } from '../lib/format';
import type { Page } from '../lib/types';
import { useApi } from '../lib/useApi';
import { useFilters } from '../lib/useFilters';
import { EmptyState, ErrorState, PageHeader, Pagination, SkeletonRows, StatusBadge } from './ui';

interface Order {
  id: number;
  number: string;
  status: string;
  warehouseCode: string;
  total: number;
  lines: unknown[];
}

export default function OrderList<T extends Order>({ title, description, path, statuses, party, partyLabel, when, whenLabel }: {
  title: string;
  description: string;
  path: string;
  statuses: string[];
  party: (o: T) => string;
  partyLabel: string;
  when: (o: T) => string | undefined;
  whenLabel: string;
}) {
  const { can } = useAuth();
  const [params, set] = useFilters();
  const status = params.get('status') ?? '';
  const q = params.get('q') ?? '';
  const page = Number(params.get('page') ?? 0);
  const [search, setSearch] = useState(q);

  useEffect(() => {
    if (search === q) return;
    const t = setTimeout(() => set({ q: search.trim() || null }), 300);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [search]);

  const { data, error, reload } = useApi<Page<T>>(`/api${path}${query({ status, q, page, size: 20 })}`);

  return (
    <>
      <PageHeader
        title={title}
        description={description}
        actions={
          can('ADMIN', 'MANAGER') && (
            <Link to={`${path}/new`} className="btn btn-primary">
              New order
            </Link>
          )
        }
      />
      <div className="card mb-4 flex flex-col gap-3 p-3 sm:flex-row sm:items-center sm:p-4">
        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter by status">
          {['', ...statuses].map((s) => (
            <button
              key={s || 'all'}
              type="button"
              aria-pressed={status === s}
              onClick={() => set({ status: s || null })}
              className={`rounded-full px-3 py-1.5 text-sm font-medium transition-colors ${
                status === s
                  ? 'bg-primary text-white dark:bg-indigo-500'
                  : 'bg-slate-100 text-slate-700 hover:bg-slate-200 dark:bg-slate-800 dark:text-slate-300 dark:hover:bg-slate-700'
              }`}
            >
              {s ? titleCase(s) : 'All'}
            </button>
          ))}
        </div>
        <div className="sm:ml-auto sm:w-64">
          <label htmlFor="order-search" className="sr-only">
            Search orders
          </label>
          <input id="order-search" type="search" className="field" placeholder={`Number or ${partyLabel.toLowerCase()}`} value={search} onChange={(e) => setSearch(e.target.value)} />
        </div>
      </div>

      {error ? (
        <ErrorState error={error} onRetry={reload} />
      ) : (
        <div className="card overflow-x-auto p-0">
          <table className="data-table">
            <caption className="sr-only">{title}</caption>
            <thead>
              <tr>
                <th scope="col">Order</th>
                <th scope="col">{partyLabel}</th>
                <th scope="col" className="hidden md:table-cell">
                  {whenLabel}
                </th>
                <th scope="col" className="text-right">
                  Total
                </th>
              </tr>
            </thead>
            {!data ? (
              <SkeletonRows cols={4} />
            ) : (
              <tbody>
                {data.content.map((o) => (
                  <tr key={o.id}>
                    <td className="whitespace-nowrap">
                      <Link to={`${path}/${o.id}`} className="font-mono font-medium text-slate-900 hover:underline dark:text-white">
                        {o.number}
                      </Link>
                      <span className="mt-0.5 block">
                        <StatusBadge status={o.status} />
                      </span>
                    </td>
                    <td>
                      {party(o)}
                      <span className="muted block text-xs">
                        {o.warehouseCode} · {o.lines.length} {o.lines.length === 1 ? 'line' : 'lines'}
                      </span>
                    </td>
                    <td className="hidden whitespace-nowrap md:table-cell">{date(when(o))}</td>
                    <td className="num text-right">{inr(o.total)}</td>
                  </tr>
                ))}
              </tbody>
            )}
          </table>
          {data?.content.length === 0 && <EmptyState title="No orders match">Try another status or search.</EmptyState>}
        </div>
      )}
      {data && (
        <Pagination page={data.page} totalPages={data.totalPages} total={data.totalElements} label="orders" onChange={(p) => set({ page: p ? String(p) : null })} />
      )}
    </>
  );
}
