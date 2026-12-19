import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { inr, inrExact, qty } from '../lib/format';
import { draftLine, type DraftLine } from '../lib/orderLines';
import type { OrderLine, Product } from '../lib/types';
import ProductPicker from './ProductPicker';

/** Editable order lines; the price defaults from the product (cost for purchases, selling price for sales). */
export function LinesEditor({ lines, onChange, priceOf, priceLabel }: {
  lines: DraftLine[];
  onChange: (lines: DraftLine[]) => void;
  priceOf: (p: Product) => number;
  priceLabel: string;
}) {
  const update = (key: number, patch: Partial<DraftLine>) => onChange(lines.map((l) => (l.key === key ? { ...l, ...patch } : l)));
  const total = lines.reduce((sum, l) => sum + (Number(l.quantity) || 0) * (Number(l.unitPrice) || 0), 0);

  return (
    <fieldset className="space-y-3">
      <legend className="mb-2 text-sm font-medium text-slate-700 dark:text-slate-300">Lines</legend>
      {lines.map((l, i) => (
        <div key={l.key} className="grid gap-2 rounded-card border border-slate-200 p-3 sm:grid-cols-[1fr_8rem_9rem_auto] sm:items-end dark:border-slate-800">
          <div className="space-y-1.5">
            <label htmlFor={`line-${l.key}-product`} className="block">
              Product {i + 1}
            </label>
            <ProductPicker
              id={`line-${l.key}-product`}
              value={l.product}
              onChange={(p) => update(l.key, { product: p, unitPrice: p ? String(priceOf(p)) : '' })}
            />
          </div>
          <div className="space-y-1.5">
            <label htmlFor={`line-${l.key}-qty`} className="block">
              Quantity
            </label>
            <input
              id={`line-${l.key}-qty`}
              type="number"
              inputMode="decimal"
              min="0.001"
              step="0.001"
              required
              className="field num"
              value={l.quantity}
              onChange={(e) => update(l.key, { quantity: e.target.value })}
            />
          </div>
          <div className="space-y-1.5">
            <label htmlFor={`line-${l.key}-price`} className="block">
              {priceLabel}
            </label>
            <input
              id={`line-${l.key}-price`}
              type="number"
              inputMode="decimal"
              min="0"
              step="0.01"
              className="field num"
              value={l.unitPrice}
              onChange={(e) => update(l.key, { unitPrice: e.target.value })}
            />
          </div>
          <button
            type="button"
            className="btn btn-ghost"
            disabled={lines.length === 1}
            onClick={() => onChange(lines.filter((x) => x.key !== l.key))}
            aria-label={`Remove line ${i + 1}`}
          >
            Remove
          </button>
        </div>
      ))}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <button type="button" className="btn btn-ghost" disabled={lines.length >= 50} onClick={() => onChange([...lines, draftLine()])}>
          + Add line
        </button>
        <p className="text-sm">
          Total <span className="num font-semibold text-slate-900 dark:text-white">{inrExact(total)}</span>
        </p>
      </div>
    </fieldset>
  );
}

export function LinesTable({ lines, total }: { lines: OrderLine[]; total: number }) {
  return (
    <div className="card overflow-x-auto p-0">
      <table className="data-table">
        <caption className="sr-only">Order lines</caption>
        <thead>
          <tr>
            <th scope="col">Product</th>
            <th scope="col" className="text-right">
              Quantity
            </th>
            <th scope="col" className="hidden text-right sm:table-cell">
              Unit price
            </th>
            <th scope="col" className="text-right">
              Amount
            </th>
          </tr>
        </thead>
        <tbody>
          {lines.map((l) => (
            <tr key={l.id}>
              <td>
                <Link to={`/products/${l.productId}`} className="font-medium text-slate-900 hover:underline dark:text-white">
                  {l.productName}
                </Link>
                <span className="muted block font-mono text-xs">{l.sku}</span>
              </td>
              <td className="num text-right whitespace-nowrap">{qty(l.quantity, l.unit)}</td>
              <td className="num hidden text-right sm:table-cell">{inrExact(l.unitPrice)}</td>
              <td className="num text-right">{inr(l.lineTotal)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="flex justify-end gap-6 border-t border-slate-200 px-4 py-3 text-sm dark:border-slate-800">
        <span className="muted font-semibold tracking-wide uppercase">Total</span>
        <span className="num font-semibold text-slate-900 dark:text-white">{inr(total)}</span>
      </p>
    </div>
  );
}

/** A button that asks for a second click instead of a browser dialog. */
export function ConfirmButton({ children, confirmLabel, onConfirm, danger = false, primary = false }: {
  children: ReactNode;
  confirmLabel: string;
  onConfirm: () => Promise<void>;
  danger?: boolean;
  primary?: boolean;
}) {
  const [asking, setAsking] = useState(false);
  const [busy, setBusy] = useState(false);
  const run = async () => {
    setBusy(true);
    try {
      await onConfirm();
    } finally {
      setBusy(false);
      setAsking(false);
    }
  };
  if (!asking) {
    return (
      <button type="button" className={`btn ${primary ? 'btn-primary' : 'btn-ghost'}`} onClick={() => setAsking(true)}>
        {children}
      </button>
    );
  }
  return (
    <span className="flex flex-wrap items-center gap-2">
      <button type="button" className={`btn ${danger ? 'btn-danger' : 'btn-primary'}`} disabled={busy} onClick={run}>
        {busy ? 'Working…' : confirmLabel}
      </button>
      <button type="button" className="btn btn-ghost" disabled={busy} onClick={() => setAsking(false)}>
        Back
      </button>
    </span>
  );
}

export function Timeline({ steps }: { steps: { label: string; at?: string; text?: string }[] }) {
  return (
    <ol className="space-y-3">
      {steps.map((s) => (
        <li key={s.label} className="flex gap-3 text-sm">
          <span aria-hidden="true" className={`mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full ${s.at ? 'bg-primary dark:bg-indigo-400' : 'border border-slate-300 dark:border-slate-600'}`} />
          <span>
            <span className={s.at ? 'font-medium text-slate-900 dark:text-white' : 'muted'}>{s.label}</span>
            <span className="muted block text-xs">{s.text ?? (s.at ? s.at : 'Not yet')}</span>
          </span>
        </li>
      ))}
    </ol>
  );
}
