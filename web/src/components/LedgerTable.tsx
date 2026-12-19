import { Link } from 'react-router';
import { dateTime, qty } from '../lib/format';
import type { LedgerEntry } from '../lib/types';
import { EmptyState, SkeletonRows, StatusBadge } from './ui';

function route(e: LedgerEntry) {
  if (e.fromWarehouse && e.toWarehouse) return `${e.fromWarehouse} → ${e.toWarehouse}`;
  if (e.toWarehouse) return `into ${e.toWarehouse}`;
  return `out of ${e.fromWarehouse}`;
}

function signed(e: LedgerEntry) {
  if (e.type === 'TRANSFER') return qty(e.quantity, e.unit);
  return `${e.toWarehouse ? '+' : '−'}${qty(e.quantity, e.unit)}`;
}

function referenceLink(ref?: string) {
  if (!ref) return null;
  if (/^PO-\d+$/.test(ref)) return <Link to={`/purchase-orders?q=${ref}`} className="link">{ref}</Link>;
  if (/^SO-\d+$/.test(ref)) return <Link to={`/sales-orders?q=${ref}`} className="link">{ref}</Link>;
  return ref;
}

export default function LedgerTable({ entries, showProduct = true, showBalance = false }: {
  entries?: LedgerEntry[];
  showProduct?: boolean;
  showBalance?: boolean;
}) {
  const cols = 4 + (showProduct ? 1 : 0) + (showBalance ? 1 : 0);
  return (
    <div className="card overflow-x-auto p-0">
      <table className="data-table">
        <caption className="sr-only">Stock movements</caption>
        <thead>
          <tr>
            <th scope="col">When</th>
            <th scope="col">Movement</th>
            {showProduct && <th scope="col">Product</th>}
            <th scope="col" className="text-right">
              Quantity
            </th>
            {showBalance && (
              <th scope="col" className="hidden text-right sm:table-cell">
                Balance
              </th>
            )}
            <th scope="col" className="hidden md:table-cell">
              Reference
            </th>
          </tr>
        </thead>
        {!entries ? (
          <SkeletonRows rows={6} cols={cols} />
        ) : (
          <tbody>
            {entries.map((e) => (
              <tr key={e.id}>
                <td className="whitespace-nowrap">
                  {dateTime(e.createdAt)}
                  {e.createdBy && <span className="muted block text-xs">{e.createdBy}</span>}
                </td>
                <td>
                  <StatusBadge status={e.type} />
                  <span className="muted block text-xs">{route(e)}</span>
                </td>
                {showProduct && (
                  <td>
                    <Link to={`/products/${e.productId}`} className="font-medium text-slate-900 hover:underline dark:text-white">
                      {e.productName}
                    </Link>
                    <span className="muted block font-mono text-xs">{e.sku}</span>
                  </td>
                )}
                <td className="num text-right font-semibold whitespace-nowrap">{signed(e)}</td>
                {showBalance && <td className="num hidden text-right sm:table-cell">{e.balanceAfter !== undefined ? qty(e.balanceAfter) : '—'}</td>}
                <td className="hidden md:table-cell">
                  {referenceLink(e.reference) ?? <span className="muted">—</span>}
                  {e.note && <span className="muted block max-w-xs truncate text-xs">{e.note}</span>}
                </td>
              </tr>
            ))}
          </tbody>
        )}
      </table>
      {entries?.length === 0 && <EmptyState title="No movements yet" />}
    </div>
  );
}
