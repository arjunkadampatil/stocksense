import OrderList from '../components/OrderList';
import type { PurchaseOrder } from '../lib/types';

export default function PurchaseOrders() {
  return (
    <OrderList<PurchaseOrder>
      title="Purchase orders"
      description="Steel, fasteners and consumables on order from suppliers. Receiving an order books the stock in."
      path="/purchase-orders"
      statuses={['DRAFT', 'ORDERED', 'RECEIVED', 'CANCELLED']}
      party={(o) => o.supplierName}
      partyLabel="Supplier"
      when={(o) => o.expectedDate}
      whenLabel="Expected"
    />
  );
}
