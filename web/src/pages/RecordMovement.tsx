import { useState, type FormEvent } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import ProductPicker from '../components/ProductPicker';
import { Field, FormError, PageHeader, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { useAuth } from '../lib/auth';
import { qty, unitLabel } from '../lib/format';
import type { LedgerEntry, MovementType, Product, ProductDetail, Warehouse } from '../lib/types';
import { useApi } from '../lib/useApi';

const TYPES: { type: MovementType; label: string; hint: string }[] = [
  { type: 'IN', label: 'Stock in', hint: 'Goods arrived without a purchase order' },
  { type: 'OUT', label: 'Stock out', hint: 'Issued to the workshop or sold over the counter' },
  { type: 'TRANSFER', label: 'Transfer', hint: 'Moved from one store to another' },
  { type: 'ADJUSTMENT', label: 'Adjustment', hint: 'Count correction, damage or scrap' },
];

function Form({ initial }: { initial: Product | null }) {
  const { can } = useAuth();
  const navigate = useNavigate();
  const toast = useToast();
  const warehouses = useApi<Warehouse[]>('/api/warehouses');
  const [type, setType] = useState<MovementType>('OUT');
  const [product, setProduct] = useState<Product | null>(initial);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [direction, setDirection] = useState<'up' | 'down'>('down');
  const [quantity, setQuantity] = useState('');
  const [unitCost, setUnitCost] = useState('');
  const [reference, setReference] = useState('');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);
  const stock = useApi<ProductDetail>(product ? `/api/products/${product.id}` : null);

  const needsFrom = type === 'OUT' || type === 'TRANSFER' || (type === 'ADJUSTMENT' && direction === 'down');
  const needsTo = type === 'IN' || type === 'TRANSFER' || (type === 'ADJUSTMENT' && direction === 'up');
  const singleStore = type === 'ADJUSTMENT';
  const available = stock.data?.stock.find((s) => String(s.warehouseId) === from)?.available ?? 0;

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!product) {
      setError(new ApiError(400, { detail: 'Choose a product.' }));
      return;
    }
    setBusy(true);
    setError(null);
    const store = singleStore ? from || to : undefined;
    try {
      const m = await api<LedgerEntry>('/api/movements', {
        method: 'POST',
        body: {
          type,
          productId: product.id,
          fromWarehouseId: needsFrom ? Number(singleStore ? store : from) : null,
          toWarehouseId: needsTo ? Number(singleStore ? store : to) : null,
          quantity: Number(quantity),
          unitCost: type === 'IN' && unitCost ? Number(unitCost) : null,
          reference: reference.trim() || null,
          note: note.trim() || null,
        },
      });
      toast(`Recorded: ${m.type.toLowerCase()} ${qty(m.quantity, m.unit)} of ${m.sku}`);
      navigate(`/products/${product.id}`);
    } catch (err) {
      setError(err instanceof ApiError ? err : new ApiError(0, { detail: 'Could not record the movement.' }));
      setBusy(false);
    }
  };

  const storeSelect = (id: string, label: string, value: string, onChange: (v: string) => void, exclude?: string) => (
    <Field label={label} htmlFor={id}>
      <select id={id} className="field" required value={value} onChange={(e) => onChange(e.target.value)}>
        <option value="" disabled>
          Choose a store
        </option>
        {warehouses.data
          ?.filter((w) => String(w.id) !== exclude)
          .map((w) => (
            <option key={w.id} value={w.id}>
              {w.code} · {w.name}
            </option>
          ))}
      </select>
    </Field>
  );

  return (
    <form onSubmit={submit} className="card max-w-3xl space-y-5">
      <fieldset>
        <legend className="mb-2 text-sm font-medium text-slate-700 dark:text-slate-300">Type of movement</legend>
        <div className="grid gap-2 sm:grid-cols-2">
          {TYPES.map((t) => {
            const disabled = t.type === 'ADJUSTMENT' && !can('ADMIN', 'MANAGER');
            return (
              <label
                key={t.type}
                className={`flex cursor-pointer gap-3 rounded-card border p-3 text-sm has-checked:border-primary has-checked:bg-primary-soft dark:has-checked:border-indigo-400 dark:has-checked:bg-indigo-500/10 ${
                  disabled ? 'cursor-not-allowed opacity-50' : ''
                } border-slate-200 dark:border-slate-700`}
              >
                <input type="radio" name="type" value={t.type} className="mt-0.5 accent-primary" checked={type === t.type} disabled={disabled} onChange={() => setType(t.type)} />
                <span>
                  <span className="font-medium text-slate-900 dark:text-white">{t.label}</span>
                  <span className="muted block text-xs">{disabled ? 'Managers and admins only' : t.hint}</span>
                </span>
              </label>
            );
          })}
        </div>
      </fieldset>

      <Field label="Product" htmlFor="product">
        <ProductPicker id="product" value={product} onChange={setProduct} required />
      </Field>

      {type === 'ADJUSTMENT' && (
        <fieldset className="flex flex-wrap gap-4 text-sm">
          <legend className="mb-2 text-sm font-medium text-slate-700 dark:text-slate-300">Direction</legend>
          <label className="flex items-center gap-2">
            <input type="radio" name="direction" className="accent-primary" checked={direction === 'down'} onChange={() => setDirection('down')} />
            Decrease (damage, scrap, count short)
          </label>
          <label className="flex items-center gap-2">
            <input type="radio" name="direction" className="accent-primary" checked={direction === 'up'} onChange={() => setDirection('up')} />
            Increase (count found more)
          </label>
        </fieldset>
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        {singleStore
          ? storeSelect('store', 'Store', from || to, (v) => {
              setFrom(v);
              setTo(v);
            })
          : (
            <>
              {needsFrom && storeSelect('from', type === 'TRANSFER' ? 'From store' : 'Store', from, setFrom, type === 'TRANSFER' ? to : undefined)}
              {needsTo && storeSelect('to', type === 'TRANSFER' ? 'To store' : 'Store', to, setTo, type === 'TRANSFER' ? from : undefined)}
            </>
          )}
      </div>
      {product && needsFrom && from && stock.data && (
        <p className="muted -mt-2 text-xs" aria-live="polite">
          {qty(available, product.unit)} available in this store.
        </p>
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        <Field label={`Quantity${product ? ` (${unitLabel(product.unit)})` : ''}`} htmlFor="quantity">
          <input id="quantity" type="number" inputMode="decimal" min="0.001" step="0.001" className="field num" required value={quantity} onChange={(e) => setQuantity(e.target.value)} />
        </Field>
        {type === 'IN' && (
          <Field label="Unit cost (₹)" htmlFor="unitCost" hint="Leave blank to use the product's cost">
            <input id="unitCost" type="number" inputMode="decimal" min="0" step="0.01" className="field num" value={unitCost} onChange={(e) => setUnitCost(e.target.value)} />
          </Field>
        )}
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Reference" htmlFor="reference" hint="Challan, job card or bill number">
          <input id="reference" className="field" maxLength={40} value={reference} onChange={(e) => setReference(e.target.value)} />
        </Field>
        <Field label="Note" htmlFor="note">
          <input id="note" className="field" maxLength={255} value={note} onChange={(e) => setNote(e.target.value)} />
        </Field>
      </div>

      <FormError error={error} />
      <div className="flex gap-2">
        <button type="submit" className="btn btn-primary" disabled={busy}>
          {busy ? 'Recording…' : 'Record movement'}
        </button>
        <button type="button" className="btn btn-ghost" onClick={() => navigate(-1)}>
          Cancel
        </button>
      </div>
    </form>
  );
}

export default function RecordMovement() {
  const [params] = useSearchParams();
  const productId = params.get('productId');
  const { data, error } = useApi<ProductDetail>(productId ? `/api/products/${productId}` : null);
  const ready = !productId || data || error;
  return (
    <>
      <PageHeader title="Record movement" description="Every movement is written to the ledger and can't be edited afterwards; fix mistakes with an adjustment." />
      {ready ? <Form key={productId ?? 'new'} initial={data?.product ?? null} /> : <p className="muted text-sm">Loading…</p>}
    </>
  );
}
