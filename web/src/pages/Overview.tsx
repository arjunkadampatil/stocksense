import { lazy, Suspense } from 'react';
import { Link } from 'react-router';
import { ErrorState, PageHeader, StatTile } from '../components/ui';
import { useAuth } from '../lib/auth';
import { dateTime, inr, inrShort, qty } from '../lib/format';
import type { Alert, DashboardStats, Page } from '../lib/types';
import { useApi } from '../lib/useApi';

// Recharts is large; loading it separately lets the heading and tiles paint first.
const MovementChart = lazy(() => import('../components/Charts').then((m) => ({ default: m.MovementChart })));
const CategoryChart = lazy(() => import('../components/Charts').then((m) => ({ default: m.CategoryChart })));

function ChartPlaceholder() {
  return <div aria-hidden="true" className="card h-[372px] animate-pulse" />;
}

function Skeleton() {
  return (
    <div aria-hidden="true">
      <div className="grid grid-cols-2 gap-3 sm:gap-4 xl:grid-cols-6">
        {Array.from({ length: 6 }, (_, i) => (
          <div key={i} className="card h-[104px] animate-pulse" />
        ))}
      </div>
      <div className="mt-4 grid gap-4 xl:grid-cols-3">
        <div className="card h-[372px] animate-pulse xl:col-span-2" />
        <div className="card h-[372px] animate-pulse" />
      </div>
    </div>
  );
}

export default function Overview() {
  const { user } = useAuth();
  const { data, error, reload } = useApi<DashboardStats>('/api/dashboard');
  const alerts = useApi<Page<Alert>>('/api/alerts?size=4');

  return (
    <>
      <PageHeader title={`Good to see you, ${user?.fullName.split(' ')[0]}`} description="Stock, orders and alerts across all three stores." />
      {error && <ErrorState error={error} onRetry={reload} />}
      {!data && !error && <Skeleton />}
      {data && (
        <>
          <div className="grid grid-cols-2 gap-3 sm:gap-4 xl:grid-cols-6">
            <StatTile label="Stock value" value={inrShort(data.stockValue)} hint="at cost, all stores" />
            <StatTile label="Products" value={data.activeProducts} hint="active SKUs" to="/products" />
            <StatTile
              label="Low stock"
              value={data.lowStockProducts}
              hint="at or below reorder level"
              to="/products?lowStock=true"
              tone={data.lowStockProducts > 0 ? 'warn' : 'default'}
            />
            <StatTile label="Open alerts" value={data.openAlerts} hint="need a look" to="/alerts" tone={data.openAlerts > 0 ? 'warn' : 'default'} />
            <StatTile label="Arriving" value={data.purchaseOrdersOpen} hint={`POs worth ${inrShort(data.purchaseOrdersOpenValue)}`} to="/purchase-orders?status=ORDERED" />
            <StatTile label="To ship" value={data.salesOrdersToShip} hint={`orders worth ${inrShort(data.salesOrdersToShipValue)}`} to="/sales-orders?status=RESERVED" />
          </div>

          <div className="mt-4 grid gap-4 xl:grid-cols-3">
            <div className="xl:col-span-2">
              <Suspense fallback={<ChartPlaceholder />}>
                <MovementChart data={data.movements} />
              </Suspense>
            </div>
            <Suspense fallback={<ChartPlaceholder />}>
              <CategoryChart data={data.stockByCategory} />
            </Suspense>
          </div>

          <div className="mt-4 grid gap-4 lg:grid-cols-2">
            <section className="card" aria-labelledby="movers">
              <h2 id="movers" className="text-base font-semibold">
                Top movers, last 30 days
              </h2>
              <p className="muted text-xs">By value shipped or issued, at cost</p>
              <ol className="mt-3 divide-y divide-slate-100 dark:divide-slate-800">
                {data.topMovers.map((m, i) => (
                  <li key={m.productId} className="flex items-center gap-3 py-2.5 text-sm">
                    <span className="num w-5 text-slate-500 dark:text-slate-400">{i + 1}</span>
                    <Link to={`/products/${m.productId}`} className="min-w-0 flex-1">
                      <span className="block truncate font-medium text-slate-900 hover:underline dark:text-white">{m.name}</span>
                      <span className="muted text-xs">
                        {m.sku} · {qty(m.quantityOut, m.unit)} out
                      </span>
                    </Link>
                    <span className="num font-semibold text-slate-900 dark:text-white">{inr(m.valueOut)}</span>
                  </li>
                ))}
                {data.topMovers.length === 0 && <li className="muted py-3 text-sm">No stock went out in the last 30 days.</li>}
              </ol>
            </section>

            <section className="card" aria-labelledby="recent-alerts">
              <div className="flex items-baseline justify-between">
                <h2 id="recent-alerts" className="text-base font-semibold">
                  Latest alerts
                </h2>
                <Link to="/alerts" className="link text-sm">
                  All alerts
                </Link>
              </div>
              <ul className="mt-3 divide-y divide-slate-100 dark:divide-slate-800">
                {alerts.data?.content.map((a) => (
                  <li key={a.id} className="py-2.5 text-sm">
                    <Link to={a.productId ? `/products/${a.productId}` : '/alerts'} className="font-medium text-slate-900 hover:underline dark:text-white">
                      {a.message}
                    </Link>
                    <span className="muted block text-xs">{dateTime(a.createdAt)}</span>
                  </li>
                ))}
                {alerts.data?.content.length === 0 && <li className="muted py-3 text-sm">Nothing needs attention.</li>}
              </ul>
            </section>
          </div>
          <p className="muted mt-4 text-xs">Updated {dateTime(data.generatedAt)}. Values are at unit cost.</p>
        </>
      )}
    </>
  );
}
