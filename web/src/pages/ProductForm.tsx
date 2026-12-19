import { useState, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router';
import { ErrorState, Field, FormError, PageHeader, useToast } from '../components/ui';
import { api, ApiError } from '../lib/api';
import { unitLabel } from '../lib/format';
import { UNITS, type Category, type Product, type ProductDetail, type Supplier } from '../lib/types';
import { useApi } from '../lib/useApi';

interface Values {
  sku: string;
  name: string;
  description: string;
  categoryId: string;
  supplierId: string;
  unit: string;
  unitCost: string;
  sellingPrice: string;
  reorderLevel: string;
}

const EMPTY: Values = { sku: '', name: '', description: '', categoryId: '', supplierId: '', unit: 'PCS', unitCost: '', sellingPrice: '', reorderLevel: '0' };

function toValues(p: Product): Values {
  return {
    sku: p.sku,
    name: p.name,
    description: p.description ?? '',
    categoryId: p.categoryId ? String(p.categoryId) : '',
    supplierId: p.supplierId ? String(p.supplierId) : '',
    unit: p.unit,
    unitCost: String(p.unitCost),
    sellingPrice: String(p.sellingPrice),
    reorderLevel: String(p.reorderLevel),
  };
}

function Form({ product }: { product?: Product }) {
  const navigate = useNavigate();
  const toast = useToast();
  const categories = useApi<Category[]>('/api/categories');
  const suppliers = useApi<Supplier[]>('/api/suppliers');
  const [v, setV] = useState<Values>(product ? toValues(product) : EMPTY);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);
  const bind = (k: keyof Values) => ({
    id: k,
    name: k,
    value: v[k],
    onChange: (e: { target: { value: string } }) => setV((s) => ({ ...s, [k]: e.target.value })),
  });

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const body = {
      sku: v.sku.trim(),
      name: v.name.trim(),
      description: v.description.trim() || null,
      categoryId: v.categoryId ? Number(v.categoryId) : null,
      supplierId: v.supplierId ? Number(v.supplierId) : null,
      unit: v.unit,
      unitCost: Number(v.unitCost),
      sellingPrice: Number(v.sellingPrice),
      reorderLevel: Number(v.reorderLevel),
      version: product?.version,
    };
    try {
      const saved = await api<Product>(product ? `/api/products/${product.id}` : '/api/products', { method: product ? 'PUT' : 'POST', body });
      toast(product ? 'Product saved' : `${saved.sku} created`);
      navigate(`/products/${saved.id}`);
    } catch (err) {
      setError(err instanceof ApiError ? err : new ApiError(0, { detail: 'Could not save. Try again.' }));
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="card max-w-3xl space-y-5" noValidate={false}>
      <div className="grid gap-4 sm:grid-cols-[12rem_1fr]">
        <Field label="SKU" htmlFor="sku" hint="Letters, digits, dot, dash or underscore">
          <input {...bind('sku')} className="field font-mono uppercase" required maxLength={40} pattern="[A-Za-z0-9][A-Za-z0-9._\-]{1,39}" />
        </Field>
        <Field label="Name" htmlFor="name">
          <input {...bind('name')} className="field" required maxLength={160} />
        </Field>
      </div>
      <Field label="Description" htmlFor="description">
        <textarea {...bind('description')} className="field min-h-20" maxLength={1000} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Category" htmlFor="categoryId">
          <select {...bind('categoryId')} className="field">
            <option value="">None</option>
            {categories.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Usual supplier" htmlFor="supplierId">
          <select {...bind('supplierId')} className="field">
            <option value="">None</option>
            {suppliers.data?.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
        </Field>
      </div>
      <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
        <Field label="Unit" htmlFor="unit">
          <select {...bind('unit')} className="field">
            {UNITS.map((u) => (
              <option key={u} value={u}>
                {unitLabel(u)}
              </option>
            ))}
          </select>
        </Field>
        <Field label="Unit cost (₹)" htmlFor="unitCost">
          <input {...bind('unitCost')} type="number" inputMode="decimal" min="0" step="0.01" className="field num" required />
        </Field>
        <Field label="Selling price (₹)" htmlFor="sellingPrice">
          <input {...bind('sellingPrice')} type="number" inputMode="decimal" min="0" step="0.01" className="field num" required />
        </Field>
        <Field label="Reorder level" htmlFor="reorderLevel">
          <input {...bind('reorderLevel')} type="number" inputMode="decimal" min="0" step="0.001" className="field num" required />
        </Field>
      </div>
      <FormError error={error} />
      <div className="flex gap-2">
        <button type="submit" className="btn btn-primary" disabled={busy}>
          {busy ? 'Saving…' : product ? 'Save changes' : 'Create product'}
        </button>
        <button type="button" className="btn btn-ghost" onClick={() => navigate(-1)}>
          Cancel
        </button>
      </div>
    </form>
  );
}

export default function ProductForm() {
  const { id } = useParams();
  const { data, error, reload } = useApi<ProductDetail>(id ? `/api/products/${id}` : null);
  if (!id) {
    return (
      <>
        <PageHeader back={{ to: '/products', label: 'Products' }} title="New product" description="Opening stock is recorded separately, as an IN movement." />
        <Form />
      </>
    );
  }
  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (!data) return <p className="muted py-10 text-center text-sm">Loading…</p>;
  return (
    <>
      <PageHeader back={{ to: `/products/${id}`, label: data.product.name }} title={`Edit ${data.product.sku}`} />
      <Form key={data.product.version} product={data.product} />
    </>
  );
}
