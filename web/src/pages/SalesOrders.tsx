import OrderList from '../components/OrderList';
import type { SalesOrder } from '../lib/types';

export default function SalesOrders() {
  return (
    <OrderList<SalesOrder>
      title="Sales orders"
      description="Customer orders. Reserving holds the stock; shipping books it out."
      path="/sales-orders"
      statuses={['DRAFT', 'RESERVED', 'SHIPPED', 'CANCELLED']}
      party={(o) => o.customerName}
      partyLabel="Customer"
      when={(o) => o.createdAt}
      whenLabel="Created"
    />
  );
}
