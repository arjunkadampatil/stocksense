import type { OrderLine, Product } from './types';

export interface DraftLine {
  key: number;
  product: Product | null;
  quantity: string;
  unitPrice: string;
}

let nextKey = 1;

export function draftLine(product: Product | null = null, quantity = '', unitPrice = ''): DraftLine {
  return { key: nextKey++, product, quantity, unitPrice };
}

export function fromOrderLine(l: OrderLine): DraftLine {
  const product = { id: l.productId, sku: l.sku, name: l.productName, unit: l.unit } as Product;
  return draftLine(product, String(l.quantity), String(l.unitPrice));
}

export function toLineRequests(lines: DraftLine[]) {
  return lines
    .filter((l) => l.product)
    .map((l) => ({ productId: l.product!.id, quantity: Number(l.quantity), unitPrice: l.unitPrice === '' ? null : Number(l.unitPrice) }));
}
