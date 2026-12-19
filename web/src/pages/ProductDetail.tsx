import { useState } from 'react';
import { Link, useParams } from 'react-router';
import LedgerTable from '../components/LedgerTable';
import { Badge, ErrorState, LowStockBadge, PageHeader, Pagination, StatTile, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { useAuth } from '../lib/auth';
import { inr, inrExact, qty } from '../lib/format';
import type { LedgerEntry, Page, ProductDetail as Detail } from '../lib/types';
import { useApi } from '../lib/useApi';

export default function ProductDetail() {
  const { id } = useParams();
  const { can } = useAuth();
  const toast = useToast();
  const [page, setPage] = useState(0);
  const [confirming, setConfirming] = useState(false);
  const { data, error, reload } = useApi<Detail>(`/api/products/${id}`);
  const ledger = useApi<Page<LedgerEntry>>(`/api/products/${id}/ledger?page=${page}&size=15`);

  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (!data) return <p className="muted py-10 text-center text-sm">Loading…</p>;
  const p = data.product;

  const toggleActive = async () => {
    try {
      await api(p.active ? `/api/products/${p.id}` : `/api/products/${p.id}/restore`, { method: p.active ? 'DELETE' : 'POST' });
      toast(p.active ? `${p.sku} archived` : `${p.sku} restored`);
      setConfirming(false);
      reload();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not update the product.', 'error');
    }
  };

  return (
    <>
      <PageHeader
        back={{ to: '/products', label: 'Products' }}
        title={p.name}
        description={
          <span className="flex flex-wrap items-center gap-2">
            <span className="font-mono">{p.sku}</span>
            {p.categoryName && <span>· {p.categoryName}</span>}
            {p.supplierName && <span>· from {p.supplierName}</span>}
            {p.lowStock && <LowStockBadge />}
            {!p.active && <Badge tone="red">Archived</Badge>}
          </span>
        }
        actions={
          <>
            {p.active && (
              <Link to={`/movements/new?productId=${p.id}`} className="btn btn-primary">
                Record movement
              </Link>
            )}
            {can('ADMIN', 'MANAGER') && p.active && (
              <Link to={`/products/${p.id}/edit`} className="btn btn-ghost">
                Edit
              </Link>
            )}
            {can('ADMIN') &&
              (confirming ? (
                <span className="flex items-center gap-2">
                  <button type="button" className="btn btn-danger" onClick={toggleActive}>
                    Yes, archive
                  </button>
                  <button type="button" className="btn btn-ghost" onClick={() => setConfirming(false)}>
                    Keep
                  </button>
                </span>
              ) : (
                <button type="button" className="btn btn-ghost" onClick={() => (p.active ? setConfirming(true) : toggleActive())}>
                  {p.active ? 'Archive' : 'Restore'}
                </button>
              ))}
          </>
        }
      />

      <div className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4">
        <StatTile label="Available" value={qty(p.available, p.unit)} hint={p.reserved > 0 ? `${qty(p.onHand)} on hand, ${qty(p.reserved)} reserved` : 'nothing reserved'} tone={p.lowStock ? 'warn' : 'default'} />
        <StatTile label="Reorder level" value={qty(p.reorderLevel, p.unit)} hint="alert when available drops to this" />
        <StatTile label="Unit cost" value={inrExact(p.unitCost)} hint={`sells at ${inrExact(p.sellingPrice)}`} />
        <StatTile label="Stock value" value={inr(p.stockValue)} hint="on hand × unit cost" />
      </div>

      <section className="card mt-4 overflow-x-auto p-0" aria-labelledby="by-store">
        <h2 id="by-store" className="px-4 pt-4 text-base font-semibold">
          Stock by store
        </h2>
        <table className="data-table">
          <thead>
            <tr>
              <th scope="col">Store</th>
              <th scope="col" className="text-right">
                On hand
              </th>
              <th scope="col" className="text-right">
                Reserved
              </th>
              <th scope="col" className="text-right">
                Available
              </th>
            </tr>
          </thead>
          <tbody>
            {data.stock.map((s) => (
              <tr key={s.warehouseId}>
                <td>
                  <span className="font-medium text-slate-900 dark:text-white">{s.warehouseCode}</span>
                  <span className="muted block text-xs">{s.warehouseName}</span>
                </td>
                <td className="num text-right">{qty(s.quantity)}</td>
                <td className="num text-right">{qty(s.reserved)}</td>
                <td className="num text-right font-semibold">{qty(s.available)}</td>
              </tr>
            ))}
            {data.stock.length === 0 && (
              <tr>
                <td colSpan={4} className="muted text-center">
                  Not stocked in any store yet.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </section>

      <section className="mt-4" aria-labelledby="ledger">
        <h2 id="ledger" className="mb-2 text-base font-semibold">
          Movement ledger
        </h2>
        <p className="muted mb-3 text-xs">Append-only: corrections are new adjustments, never edits. Balance is the total across stores after each movement.</p>
        {ledger.error ? (
          <ErrorState error={ledger.error} onRetry={ledger.reload} />
        ) : (
          <LedgerTable entries={ledger.data?.content} showProduct={false} showBalance />
        )}
        {ledger.data && (
          <Pagination page={ledger.data.page} totalPages={ledger.data.totalPages} total={ledger.data.totalElements} label="movements" onChange={setPage} />
        )}
      </section>
    </>
  );
}
