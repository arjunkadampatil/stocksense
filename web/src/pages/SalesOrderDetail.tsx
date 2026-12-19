import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { ConfirmButton, LinesTable, Timeline } from '../components/orders';
import { ErrorState, FormError, PageHeader, StatusBadge, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { useAuth } from '../lib/auth';
import { dateTime } from '../lib/format';
import type { SalesOrder } from '../lib/types';
import { useApi } from '../lib/useApi';

export default function SalesOrderDetail() {
  const { id } = useParams();
  const { can } = useAuth();
  const toast = useToast();
  const [failure, setFailure] = useState<ApiError | null>(null);
  const { data: o, error, reload } = useApi<SalesOrder>(`/api/sales-orders/${id}`);

  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (!o) return <p className="muted py-10 text-center text-sm">Loading…</p>;

  const act = (action: string, done: string) => async () => {
    setFailure(null);
    try {
      await api(`/api/sales-orders/${o.id}/${action}`, { method: 'POST' });
      toast(done);
    } catch (e) {
      setFailure(e instanceof ApiError ? e : new ApiError(0, { detail: 'Something went wrong.' }));
    }
    reload();
  };
  const manager = can('ADMIN', 'MANAGER');

  return (
    <>
      <PageHeader
        back={{ to: '/sales-orders', label: 'Sales orders' }}
        title={
          <span className="flex flex-wrap items-center gap-3">
            <span className="num">{o.number}</span>
            <StatusBadge status={o.status} />
          </span>
        }
        description={`${o.customerName}, shipping from ${o.warehouseCode}`}
        actions={
          <>
            {o.status === 'DRAFT' && manager && (
              <>
                <Link to={`/sales-orders/${o.id}/edit`} className="btn btn-ghost">
                  Edit
                </Link>
                <ConfirmButton primary confirmLabel="Yes, reserve stock" onConfirm={act('reserve', `Stock reserved for ${o.number}`)}>
                  Reserve stock
                </ConfirmButton>
              </>
            )}
            {o.status === 'RESERVED' && (
              <ConfirmButton primary confirmLabel="Yes, shipped" onConfirm={act('ship', `${o.number} shipped; stock booked out`)}>
                Ship order
              </ConfirmButton>
            )}
            {(o.status === 'DRAFT' || o.status === 'RESERVED') && manager && (
              <ConfirmButton danger confirmLabel="Yes, cancel order" onConfirm={act('cancel', `${o.number} cancelled`)}>
                Cancel order
              </ConfirmButton>
            )}
          </>
        }
      />
      {failure && (
        <div className="mb-4">
          <FormError error={failure} />
        </div>
      )}
      <div className="grid items-start gap-4 lg:grid-cols-[1fr_18rem]">
        <LinesTable lines={o.lines} total={o.total} />
        <aside className="card space-y-4">
          <Timeline
            steps={[
              { label: 'Drafted', at: dateTime(o.createdAt) },
              { label: 'Stock reserved', at: o.reservedAt && dateTime(o.reservedAt) },
              o.cancelledAt ? { label: 'Cancelled', at: dateTime(o.cancelledAt) } : { label: 'Shipped', at: o.shippedAt && dateTime(o.shippedAt) },
            ]}
          />
          {o.status === 'SHIPPED' && (
            <Link to={`/movements?reference=${o.number}`} className="link block text-sm">
              See the stock movements
            </Link>
          )}
          {o.notes && <p className="muted border-t border-slate-100 pt-3 text-sm dark:border-slate-800">{o.notes}</p>}
        </aside>
      </div>
    </>
  );
}
