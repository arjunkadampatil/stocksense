import { useEffect, useState } from 'react';
import { Link } from 'react-router';
import LedgerTable from '../components/LedgerTable';
import { ErrorState, PageHeader, Pagination } from '../components/ui';
import { query } from '../lib/api';
import { titleCase } from '../lib/format';
import type { LedgerEntry, Page, Warehouse } from '../lib/types';
import { useApi } from '../lib/useApi';
import { useFilters } from '../lib/useFilters';

const TYPES = ['IN', 'OUT', 'TRANSFER', 'ADJUSTMENT'];

export default function Movements() {
  const [params, set] = useFilters();
  const type = params.get('type') ?? '';
  const warehouseId = params.get('warehouseId') ?? '';
  const reference = params.get('reference') ?? '';
  const page = Number(params.get('page') ?? 0);
  const [ref, setRef] = useState(reference);

  useEffect(() => {
    if (ref === reference) return;
    const t = setTimeout(() => set({ reference: ref.trim() || null }), 300);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ref]);

  const warehouses = useApi<Warehouse[]>('/api/warehouses');
  const { data, error, reload } = useApi<Page<LedgerEntry>>(`/api/movements${query({ type, warehouseId, reference, page, size: 25 })}`);

  return (
    <>
      <PageHeader
        title="Stock ledger"
        description="Every movement across all stores, newest first. Entries are append-only."
        actions={
          <Link to="/movements/new" className="btn btn-primary">
            Record movement
          </Link>
        }
      />
      <div className="card mb-4 grid gap-3 p-3 sm:grid-cols-3 sm:p-4">
        <div>
          <label htmlFor="type" className="sr-only">
            Type
          </label>
          <select id="type" className="field" value={type} onChange={(e) => set({ type: e.target.value || null })}>
            <option value="">All types</option>
            {TYPES.map((t) => (
              <option key={t} value={t}>
                {titleCase(t)}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="warehouse" className="sr-only">
            Store
          </label>
          <select id="warehouse" className="field" value={warehouseId} onChange={(e) => set({ warehouseId: e.target.value || null })}>
            <option value="">All stores</option>
            {warehouses.data?.map((w) => (
              <option key={w.id} value={w.id}>
                {w.code} · {w.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="reference" className="sr-only">
            Reference
          </label>
          <input id="reference" type="search" className="field" placeholder="Reference, e.g. PO-00012" value={ref} onChange={(e) => setRef(e.target.value)} />
        </div>
      </div>
      {error ? <ErrorState error={error} onRetry={reload} /> : <LedgerTable entries={data?.content} />}
      {data && (
        <Pagination page={data.page} totalPages={data.totalPages} total={data.totalElements} label="movements" onChange={(p) => set({ page: p ? String(p) : null })} />
      )}
    </>
  );
}
