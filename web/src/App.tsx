import { lazy, Suspense, type ReactNode } from 'react';
import { Navigate, Route, Routes, useLocation } from 'react-router';
import Layout from './components/Layout';
import { useAuth } from './lib/auth';
import type { Role } from './lib/types';
import Login from './pages/Login';
import NotFound from './pages/NotFound';

const loadOverview = () => import('./pages/Overview');
const Overview = lazy(loadOverview);
// The landing page's code downloads while the session is being restored, not after.
if (window.location.pathname === '/') void loadOverview();
const Products = lazy(() => import('./pages/Products'));
const ProductDetail = lazy(() => import('./pages/ProductDetail'));
const ProductForm = lazy(() => import('./pages/ProductForm'));
const Movements = lazy(() => import('./pages/Movements'));
const RecordMovement = lazy(() => import('./pages/RecordMovement'));
const PurchaseOrders = lazy(() => import('./pages/PurchaseOrders'));
const PurchaseOrderDetail = lazy(() => import('./pages/PurchaseOrderDetail'));
const PurchaseOrderForm = lazy(() => import('./pages/PurchaseOrderForm'));
const SalesOrders = lazy(() => import('./pages/SalesOrders'));
const SalesOrderDetail = lazy(() => import('./pages/SalesOrderDetail'));
const SalesOrderForm = lazy(() => import('./pages/SalesOrderForm'));
const Alerts = lazy(() => import('./pages/Alerts'));
const Audit = lazy(() => import('./pages/Audit'));

function Loading() {
  return (
    <p role="status" className="muted py-10 text-center text-sm">
      Loading…
    </p>
  );
}

function Protected({ roles, children }: { roles?: Role[]; children: ReactNode }) {
  const { user, ready } = useAuth();
  const location = useLocation();
  if (!ready) return <Loading />;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  return (
    <Layout>
      <Suspense fallback={<Loading />}>{roles && !roles.includes(user.role) ? <NotFound forbidden /> : children}</Suspense>
    </Layout>
  );
}

const MANAGERS: Role[] = ['ADMIN', 'MANAGER'];

export default function App() {
  const { ready } = useAuth();
  const page = (el: ReactNode, roles?: Role[]) => <Protected roles={roles}>{el}</Protected>;
  return (
    <Routes>
      <Route path="/login" element={ready ? <Login /> : <Loading />} />
      <Route path="/" element={page(<Overview />)} />
      <Route path="/products" element={page(<Products />)} />
      <Route path="/products/new" element={page(<ProductForm />, MANAGERS)} />
      <Route path="/products/:id" element={page(<ProductDetail />)} />
      <Route path="/products/:id/edit" element={page(<ProductForm />, MANAGERS)} />
      <Route path="/movements" element={page(<Movements />)} />
      <Route path="/movements/new" element={page(<RecordMovement />)} />
      <Route path="/purchase-orders" element={page(<PurchaseOrders />)} />
      <Route path="/purchase-orders/new" element={page(<PurchaseOrderForm />, MANAGERS)} />
      <Route path="/purchase-orders/:id" element={page(<PurchaseOrderDetail />)} />
      <Route path="/purchase-orders/:id/edit" element={page(<PurchaseOrderForm />, MANAGERS)} />
      <Route path="/sales-orders" element={page(<SalesOrders />)} />
      <Route path="/sales-orders/new" element={page(<SalesOrderForm />, MANAGERS)} />
      <Route path="/sales-orders/:id" element={page(<SalesOrderDetail />)} />
      <Route path="/sales-orders/:id/edit" element={page(<SalesOrderForm />, MANAGERS)} />
      <Route path="/alerts" element={page(<Alerts />)} />
      <Route path="/audit" element={page(<Audit />, ['ADMIN'])} />
      <Route path="*" element={page(<NotFound />)} />
    </Routes>
  );
}
