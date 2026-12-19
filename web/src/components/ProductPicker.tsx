import { useEffect, useId, useState } from 'react';
import { api, query } from '../lib/api';
import { qty } from '../lib/format';
import type { Page, Product } from '../lib/types';

/** An accessible combobox that searches products by SKU or name as you type. */
export default function ProductPicker({ id, value, onChange, required }: {
  id: string;
  value: Product | null;
  onChange: (p: Product | null) => void;
  required?: boolean;
}) {
  const [text, setText] = useState(value ? `${value.sku} · ${value.name}` : '');
  const [results, setResults] = useState<Product[]>([]);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const [term, setTerm] = useState<string | null>(null);
  const listId = useId();

  useEffect(() => {
    if (term === null) return;
    const controller = new AbortController();
    const t = setTimeout(() => {
      api<Page<Product>>(`/api/products${query({ q: term.trim(), size: 8, sort: 'sku' })}`, { signal: controller.signal })
        .then((p) => {
          setResults(p.content);
          setActive(0);
          setOpen(true);
        })
        .catch(() => {});
    }, 200);
    return () => {
      clearTimeout(t);
      controller.abort();
    };
  }, [term]);

  const choose = (p: Product) => {
    setTerm(null);
    onChange(p);
    setText(`${p.sku} · ${p.name}`);
    setOpen(false);
  };

  return (
    <div className="relative">
      <input
        id={id}
        className="field"
        role="combobox"
        aria-expanded={open && results.length > 0}
        aria-controls={listId}
        aria-autocomplete="list"
        aria-activedescendant={open && results[active] ? `${listId}-${results[active].id}` : undefined}
        placeholder="Search by SKU or name, e.g. MS-SH-2"
        autoComplete="off"
        required={required}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setTerm(e.target.value);
          if (value) onChange(null);
        }}
        onFocus={() => {
          if (value) return;
          if (term === text && results.length) setOpen(true);
          else setTerm(text);
        }}
        onBlur={() => setTimeout(() => setOpen(false), 150)}
        onKeyDown={(e) => {
          if (!open || !results.length) return;
          if (e.key === 'ArrowDown') {
            e.preventDefault();
            setActive((a) => Math.min(a + 1, results.length - 1));
          } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            setActive((a) => Math.max(a - 1, 0));
          } else if (e.key === 'Enter') {
            e.preventDefault();
            choose(results[active]);
          } else if (e.key === 'Escape') {
            setOpen(false);
          }
        }}
      />
      {open && (
        <ul id={listId} role="listbox" className="absolute z-20 mt-1 max-h-72 w-full overflow-auto rounded-card border border-slate-200 bg-white py-1 shadow-lg dark:border-slate-700 dark:bg-slate-900">
          {results.length === 0 && <li className="muted px-3 py-2 text-sm">No products match.</li>}
          {results.map((p, i) => (
            <li
              key={p.id}
              id={`${listId}-${p.id}`}
              role="option"
              aria-selected={i === active}
              onMouseDown={(e) => {
                e.preventDefault();
                choose(p);
              }}
              onMouseEnter={() => setActive(i)}
              className={`cursor-pointer px-3 py-2 text-sm ${i === active ? 'bg-primary-soft dark:bg-indigo-500/15' : ''}`}
            >
              <span className="font-medium text-slate-900 dark:text-white">{p.sku}</span> · {p.name}
              <span className="muted block text-xs">{qty(p.available, p.unit)} available</span>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
