import { Link, useParams } from 'react-router';
import { ConfirmButton, LinesTable, Timeline } from '../components/orders';
import { ErrorState, PageHeader, StatusBadge, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { useAuth } from '../lib/auth';
import { date, dateTime } from '../lib/format';
import type { PurchaseOrder } from '../lib/types';
import { useApi } from '../lib/useApi';

export default function PurchaseOrderDetail() {
  const { id } = useParams();
  const { can } = useAuth();
  const toast = useToast();
  const { data: o, error, reload } = useApi<PurchaseOrder>(`/api/purchase-orders/${id}`);

  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (!o) return <p className="muted py-10 text-center text-sm">Loading…</p>;

  const act = (action: string, done: string) => async () => {
    try {
      await api(`/api/purchase-orders/${o.id}/${action}`, { method: 'POST' });
      toast(done);
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Something went wrong.', 'error');
    }
    reload();
  };
  const manager = can('ADMIN', 'MANAGER');

  return (
    <>
      <PageHeader
        back={{ to: '/purchase-orders', label: 'Purchase orders' }}
        title={
          <span className="flex flex-wrap items-center gap-3">
            <span className="num">{o.number}</span>
            <StatusBadge status={o.status} />
          </span>
        }
        description={`${o.supplierName}, delivering to ${o.warehouseCode}`}
        actions={
          <>
            {o.status === 'DRAFT' && manager && (
              <>
                <Link to={`/purchase-orders/${o.id}/edit`} className="btn btn-ghost">
                  Edit
                </Link>
                <ConfirmButton primary confirmLabel="Yes, place order" onConfirm={act('order', `${o.number} placed with ${o.supplierName}`)}>
                  Place order
                </ConfirmButton>
              </>
            )}
            {o.status === 'ORDERED' && (
              <ConfirmButton primary confirmLabel="Yes, goods received" onConfirm={act('receive', `${o.number} received; stock booked in`)}>
                Receive goods
              </ConfirmButton>
            )}
            {(o.status === 'DRAFT' || o.status === 'ORDERED') && manager && (
              <ConfirmButton danger confirmLabel="Yes, cancel order" onConfirm={act('cancel', `${o.number} cancelled`)}>
                Cancel order
              </ConfirmButton>
            )}
          </>
        }
      />
      <div className="grid items-start gap-4 lg:grid-cols-[1fr_18rem]">
        <LinesTable lines={o.lines} total={o.total} />
        <aside className="card space-y-4">
          <Timeline
            steps={[
              { label: 'Drafted', at: dateTime(o.createdAt) },
              { label: 'Ordered', at: o.orderedAt && dateTime(o.orderedAt) },
              o.cancelledAt
                ? { label: 'Cancelled', at: dateTime(o.cancelledAt) }
                : { label: 'Received', at: o.receivedAt && dateTime(o.receivedAt), text: o.receivedAt ? undefined : o.expectedDate ? `Expected ${date(o.expectedDate)}` : undefined },
            ]}
          />
          {o.status === 'RECEIVED' && (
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
