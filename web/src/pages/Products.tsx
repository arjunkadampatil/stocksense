import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router';
import { EmptyState, ErrorState, FormError, LowStockBadge, PageHeader, Pagination, SkeletonRows, useToast } from '../components/ui';
import { api, ApiError, download, query } from '../lib/api';
import { useAuth } from '../lib/auth';
import { inr, qty } from '../lib/format';
import type { Category, Page, Product } from '../lib/types';
import { useApi } from '../lib/useApi';
import { useFilters } from '../lib/useFilters';

const SORTS = [
  { value: 'sku,asc', label: 'SKU' },
  { value: 'name,asc', label: 'Name' },
  { value: 'unitCost,desc', label: 'Unit cost, highest' },
  { value: 'updatedAt,desc', label: 'Recently updated' },
];

function CsvImport({ onDone }: { onDone: () => void }) {
  const toast = useToast();
  const input = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  const upload = async (file: File) => {
    setBusy(true);
    setError(null);
    const form = new FormData();
    form.append('file', file);
    try {
      const r = await api<{ created: number; updated: number }>('/api/products/import', { method: 'POST', body: form });
      toast(`Imported: ${r.created} new, ${r.updated} updated`);
      onDone();
    } catch (e) {
      setError(e instanceof ApiError ? e : new ApiError(0, { detail: 'Upload failed.' }));
    } finally {
      setBusy(false);
      if (input.current) input.current.value = '';
    }
  };

  return (
    <>
      <label className={`btn btn-ghost cursor-pointer ${busy ? 'pointer-events-none opacity-60' : ''}`}>
        {busy ? 'Importing…' : 'Import CSV'}
        <input ref={input} type="file" accept=".csv,text/csv" className="sr-only" onChange={(e) => e.target.files?.[0] && upload(e.target.files[0])} />
      </label>
      {error && (
        <div className="w-full basis-full">
          <FormError error={error} />
        </div>
      )}
    </>
  );
}

export default function Products() {
  const { can } = useAuth();
  const toast = useToast();
  const [params, set] = useFilters();
  const q = params.get('q') ?? '';
  const categoryId = params.get('categoryId') ?? '';
  const lowStock = params.get('lowStock') === 'true';
  const archived = params.get('archived') === 'true';
  const sort = params.get('sort') ?? 'sku,asc';
  const page = Number(params.get('page') ?? 0);
  const [search, setSearch] = useState(q);

  useEffect(() => {
    if (search === q) return;
    const t = setTimeout(() => set({ q: search.trim() || null }), 300);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [search]);

  const categories = useApi<Category[]>('/api/categories');
  const { data, error, loading, reload } = useApi<Page<Product>>(
    `/api/products${query({ q, categoryId, lowStock: lowStock || undefined, active: archived ? false : undefined, sort, page, size: 20 })}`,
  );

  const exportCsv = async () => {
    try {
      await download('/api/products/export.csv', 'stocksense-products.csv');
    } catch {
      toast('Export failed. Try again.', 'error');
    }
  };

  return (
    <>
      <PageHeader
        title="Products"
        description="Stock on hand across all stores, valued at unit cost."
        actions={
          <>
            <button type="button" className="btn btn-ghost" onClick={exportCsv}>
              Export CSV
            </button>
            {can('ADMIN', 'MANAGER') && (
              <>
                <CsvImport onDone={reload} />
                <Link to="/products/new" className="btn btn-primary">
                  New product
                </Link>
              </>
            )}
          </>
        }
      />

      <div className="card mb-4 grid gap-3 p-3 sm:grid-cols-2 sm:p-4 lg:grid-cols-[1fr_12rem_12rem_auto]">
        <div>
          <label htmlFor="product-search" className="sr-only">
            Search products
          </label>
          <input
            id="product-search"
            type="search"
            className="field"
            placeholder="Search SKU or name"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
        <div>
          <label htmlFor="category" className="sr-only">
            Category
          </label>
          <select id="category" className="field" value={categoryId} onChange={(e) => set({ categoryId: e.target.value || null })}>
            <option value="">All categories</option>
            {categories.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label htmlFor="sort" className="sr-only">
            Sort by
          </label>
          <select id="sort" className="field" value={sort} onChange={(e) => set({ sort: e.target.value === 'sku,asc' ? null : e.target.value })}>
            {SORTS.map((s) => (
              <option key={s.value} value={s.value}>
                Sort: {s.label}
              </option>
            ))}
          </select>
        </div>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm">
          <label className="flex items-center gap-2">
            <input type="checkbox" className="h-4 w-4 accent-primary" checked={lowStock} onChange={(e) => set({ lowStock: e.target.checked ? 'true' : null })} />
            Low stock only
          </label>
          {can('ADMIN') && (
            <label className="flex items-center gap-2">
              <input type="checkbox" className="h-4 w-4 accent-primary" checked={archived} onChange={(e) => set({ archived: e.target.checked ? 'true' : null })} />
              Archived
            </label>
          )}
        </div>
      </div>

      {error ? (
        <ErrorState error={error} onRetry={reload} />
      ) : (
        <div className="card overflow-x-auto p-0">
          <table className="data-table">
            <caption className="sr-only">Products</caption>
            <thead>
              <tr>
                <th scope="col">Product</th>
                <th scope="col" className="hidden md:table-cell">
                  Category
                </th>
                <th scope="col" className="text-right">
                  Available
                </th>
                <th scope="col" className="hidden text-right sm:table-cell">
                  Reorder at
                </th>
                <th scope="col" className="hidden text-right lg:table-cell">
                  Stock value
                </th>
              </tr>
            </thead>
            {loading && !data ? (
              <SkeletonRows cols={5} />
            ) : (
              <tbody>
                {data?.content.map((p) => (
                  <tr key={p.id}>
                    <td>
                      <Link to={`/products/${p.id}`} className="font-medium text-slate-900 hover:underline dark:text-white">
                        {p.name}
                      </Link>
                      <span className="muted flex flex-wrap items-center gap-2 text-xs">
                        <span className="font-mono">{p.sku}</span>
                        {p.lowStock && <LowStockBadge />}
                      </span>
                    </td>
                    <td className="hidden md:table-cell">{p.categoryName ?? '—'}</td>
                    <td className="num text-right">
                      {qty(p.available, p.unit)}
                      {p.reserved > 0 && <span className="muted block text-xs">{qty(p.reserved)} reserved</span>}
                    </td>
                    <td className="num hidden text-right sm:table-cell">{qty(p.reorderLevel)}</td>
                    <td className="num hidden text-right lg:table-cell">{inr(p.stockValue)}</td>
                  </tr>
                ))}
              </tbody>
            )}
          </table>
          {data?.content.length === 0 && (
            <EmptyState title="No products match">Try a different search or clear the filters.</EmptyState>
          )}
        </div>
      )}
      {data && (
        <Pagination page={data.page} totalPages={data.totalPages} total={data.totalElements} label="products" onChange={(p) => set({ page: p ? String(p) : null })} />
      )}
    </>
  );
}
