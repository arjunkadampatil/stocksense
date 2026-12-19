export type Role = 'ADMIN' | 'MANAGER' | 'STAFF';
export type Unit = 'PCS' | 'KG' | 'METRE' | 'SHEET' | 'LENGTH' | 'BOX' | 'LITRE' | 'SET';
export type MovementType = 'IN' | 'OUT' | 'TRANSFER' | 'ADJUSTMENT';
export type PurchaseOrderStatus = 'DRAFT' | 'ORDERED' | 'RECEIVED' | 'CANCELLED';
export type SalesOrderStatus = 'DRAFT' | 'RESERVED' | 'SHIPPED' | 'CANCELLED';

export const UNITS: Unit[] = ['PCS', 'KG', 'METRE', 'SHEET', 'LENGTH', 'BOX', 'LITRE', 'SET'];

export interface User {
  id: number;
  email: string;
  fullName: string;
  role: Role;
}

export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: User;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Category {
  id: number;
  name: string;
  description?: string;
}

export interface Supplier {
  id: number;
  name: string;
  contactName?: string;
  email?: string;
  phone?: string;
  city?: string;
  gstin?: string;
}

export interface Warehouse {
  id: number;
  code: string;
  name: string;
  city?: string;
}

export interface Product {
  id: number;
  sku: string;
  name: string;
  description?: string;
  categoryId?: number;
  categoryName?: string;
  supplierId?: number;
  supplierName?: string;
  unit: Unit;
  unitCost: number;
  sellingPrice: number;
  reorderLevel: number;
  active: boolean;
  version: number;
  onHand: number;
  reserved: number;
  available: number;
  lowStock: boolean;
  stockValue: number;
  createdAt: string;
  updatedAt: string;
}

export interface StockByWarehouse {
  warehouseId: number;
  warehouseCode: string;
  warehouseName: string;
  quantity: number;
  reserved: number;
  available: number;
}

export interface ProductDetail {
  product: Product;
  stock: StockByWarehouse[];
}

export interface LedgerEntry {
  id: number;
  type: MovementType;
  productId: number;
  sku: string;
  productName: string;
  unit: Unit;
  fromWarehouseId?: number;
  fromWarehouse?: string;
  toWarehouseId?: number;
  toWarehouse?: string;
  quantity: number;
  unitCost?: number;
  reference?: string;
  note?: string;
  createdBy?: string;
  createdAt: string;
  balanceAfter?: number;
}

export interface OrderLine {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  unit: Unit;
  quantity: number;
  unitPrice: number;
  lineTotal: number;
}

export interface PurchaseOrder {
  id: number;
  number: string;
  status: PurchaseOrderStatus;
  supplierId: number;
  supplierName: string;
  warehouseId: number;
  warehouseCode: string;
  expectedDate?: string;
  notes?: string;
  total: number;
  createdAt: string;
  orderedAt?: string;
  receivedAt?: string;
  cancelledAt?: string;
  version: number;
  lines: OrderLine[];
}

export interface SalesOrder {
  id: number;
  number: string;
  status: SalesOrderStatus;
  customerName: string;
  warehouseId: number;
  warehouseCode: string;
  notes?: string;
  total: number;
  createdAt: string;
  reservedAt?: string;
  shippedAt?: string;
  cancelledAt?: string;
  version: number;
  lines: OrderLine[];
}

export interface Alert {
  id: number;
  type: string;
  productId?: number;
  sku?: string;
  productName?: string;
  message: string;
  createdAt: string;
  closedAt?: string;
  closedBy?: string;
  closeReason?: 'ACKNOWLEDGED' | 'RESTOCKED';
}

export interface AuditEntry {
  id: number;
  actorId?: number;
  actorEmail?: string;
  action: string;
  entityType: string;
  entityId?: number;
  details?: string;
  createdAt: string;
}

export interface DayMovement {
  date: string;
  inValue: number;
  outValue: number;
  inCount: number;
  outCount: number;
}

export interface DashboardStats {
  stockValue: number;
  activeProducts: number;
  lowStockProducts: number;
  openAlerts: number;
  purchaseOrdersOpen: number;
  purchaseOrdersOpenValue: number;
  salesOrdersToShip: number;
  salesOrdersToShipValue: number;
  movements: DayMovement[];
  topMovers: { productId: number; sku: string; name: string; unit: Unit; quantityOut: number; valueOut: number }[];
  stockByCategory: { category: string; value: number }[];
  generatedAt: string;
}

export interface FieldError {
  field?: string;
  line?: number;
  message: string;
}
