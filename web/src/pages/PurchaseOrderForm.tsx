import { useState, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router';
import { LinesEditor } from '../components/orders';
import { ErrorState, Field, FormError, PageHeader, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { draftLine, fromOrderLine, toLineRequests } from '../lib/orderLines';
import type { PurchaseOrder, Supplier, Warehouse } from '../lib/types';
import { useApi } from '../lib/useApi';

function Form({ order }: { order?: PurchaseOrder }) {
  const navigate = useNavigate();
  const toast = useToast();
  const suppliers = useApi<Supplier[]>('/api/suppliers');
  const warehouses = useApi<Warehouse[]>('/api/warehouses');
  const [supplierId, setSupplierId] = useState(order ? String(order.supplierId) : '');
  const [warehouseId, setWarehouseId] = useState(order ? String(order.warehouseId) : '');
  const [expectedDate, setExpectedDate] = useState(order?.expectedDate ?? '');
  const [notes, setNotes] = useState(order?.notes ?? '');
  const [lines, setLines] = useState(order ? order.lines.map(fromOrderLine) : [draftLine()]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const body = {
      supplierId: Number(supplierId),
      warehouseId: Number(warehouseId),
      expectedDate: expectedDate || null,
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
      const saved = await api<PurchaseOrder>(order ? `/api/purchase-orders/${order.id}` : '/api/purchase-orders', { method: order ? 'PUT' : 'POST', body });
      toast(order ? `${saved.number} saved` : `Draft ${saved.number} created`);
      navigate(`/purchase-orders/${saved.id}`);
    } catch (err) {
      setError(err instanceof ApiError ? err : new ApiError(0, { detail: 'Could not save. Try again.' }));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="card max-w-4xl space-y-5">
      <div className="grid gap-4 sm:grid-cols-3">
        <Field label="Supplier" htmlFor="supplier">
          <select id="supplier" className="field" required value={supplierId} onChange={(e) => setSupplierId(e.target.value)}>
            <option value="" disabled>
              Choose a supplier
            </option>
            {suppliers.data?.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Deliver to" htmlFor="warehouse">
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
        <Field label="Expected on" htmlFor="expected">
          <input id="expected" type="date" className="field" value={expectedDate} onChange={(e) => setExpectedDate(e.target.value)} />
        </Field>
      </div>
      <LinesEditor lines={lines} onChange={setLines} priceOf={(p) => p.unitCost} priceLabel="Unit cost (₹)" />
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

export default function PurchaseOrderForm() {
  const { id } = useParams();
  const { data, error, reload } = useApi<PurchaseOrder>(id ? `/api/purchase-orders/${id}` : null);
  if (!id) {
    return (
      <>
        <PageHeader back={{ to: '/purchase-orders', label: 'Purchase orders' }} title="New purchase order" description="Saved as a draft; place it with the supplier when it's ready." />
        <Form />
      </>
    );
  }
  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (!data) return <p className="muted py-10 text-center text-sm">Loading…</p>;
  return (
    <>
      <PageHeader back={{ to: `/purchase-orders/${id}`, label: data.number }} title={`Edit ${data.number}`} />
      {data.status === 'DRAFT' ? <Form key={data.version} order={data} /> : <p className="card text-sm">Only drafts can be edited.</p>}
    </>
  );
}
