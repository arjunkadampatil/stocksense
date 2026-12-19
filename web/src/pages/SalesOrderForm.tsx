import { useState, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router';
import { LinesEditor } from '../components/orders';
import { ErrorState, Field, FormError, PageHeader, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { draftLine, fromOrderLine, toLineRequests } from '../lib/orderLines';
import type { SalesOrder, Warehouse } from '../lib/types';
import { useApi } from '../lib/useApi';

function Form({ order }: { order?: SalesOrder }) {
  const navigate = useNavigate();
  const toast = useToast();
  const warehouses = useApi<Warehouse[]>('/api/warehouses');
  const [customerName, setCustomerName] = useState(order?.customerName ?? '');
  const [warehouseId, setWarehouseId] = useState(order ? String(order.warehouseId) : '');
  const [notes, setNotes] = useState(order?.notes ?? '');
  const [lines, setLines] = useState(order ? order.lines.map(fromOrderLine) : [draftLine()]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const body = {
      customerName: customerName.trim(),
      warehouseId: Number(warehouseId),
      notes: notes.trim() || null,
      lines: toLineRequests(lines),
      version: order?.version,
    };
    if (body.lines.length === 0) {
      setError(new ApiError(400, { detail: 'Add at least one product.' }));
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const saved = await api<SalesOrder>(order ? `/api/sales-orders/${order.id}` : '/api/sales-orders', { method: order ? 'PUT' : 'POST', body });
      toast(order ? `${saved.number} saved` : `Draft ${saved.number} created`);
      navigate(`/sales-orders/${saved.id}`);
    } catch (err) {
      setError(err instanceof ApiError ? err : new ApiError(0, { detail: 'Could not save. Try again.' }));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="card max-w-4xl space-y-5">
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Customer" htmlFor="customer">
          <input id="customer" className="field" required maxLength={120} value={customerName} onChange={(e) => setCustomerName(e.target.value)} />
        </Field>
        <Field label="Ship from" htmlFor="warehouse">
          <select id="warehouse" className="field" required value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)}>
            <option value="" disabled>
              Choose a store
            </option>
            {warehouses.data?.map((w) => (
              <option key={w.id} value={w.id}>
                {w.code} · {w.name}
              </option>
            ))}
          </select>
        </Field>
      </div>
      <LinesEditor lines={lines} onChange={setLines} priceOf={(p) => p.sellingPrice} priceLabel="Unit price (₹)" />
      <Field label="Notes" htmlFor="notes">
        <textarea id="notes" className="field min-h-16" maxLength={500} value={notes} onChange={(e) => setNotes(e.target.value)} />
      </Field>
      <FormError error={error} />
      <div className="flex gap-2">
        <button type="submit" className="btn btn-primary" disabled={busy}>
          {busy ? 'Saving…' : order ? 'Save draft' : 'Create draft'}
        </button>
        <button type="button" className="btn btn-ghost" onClick={() => navigate(-1)}>
          Cancel
        </button>
      </div>
    </form>
  );
}

export default function SalesOrderForm() {
  const { id } = useParams();
  const { data, error, reload } = useApi<SalesOrder>(id ? `/api/sales-orders/${id}` : null);
  if (!id) {
    return (
      <>
        <PageHeader back={{ to: '/sales-orders', label: 'Sales orders' }} title="New sales order" description="Saved as a draft; reserve stock when the customer confirms." />
        <Form />
      </>
    );
  }
  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (!data) return <p className="muted py-10 text-center text-sm">Loading…</p>;
  return (
    <>
      <PageHeader back={{ to: `/sales-orders/${id}`, label: data.number }} title={`Edit ${data.number}`} />
      {data.status === 'DRAFT' ? <Form key={data.version} order={data} /> : <p className="card text-sm">Only drafts can be edited.</p>}
    </>
  );
}
