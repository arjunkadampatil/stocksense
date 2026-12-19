import { useEffect, useId, useState, type ReactNode } from 'react';
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { day, inr, inrShort } from '../lib/format';
import type { DashboardStats, DayMovement } from '../lib/types';

// Validated with the dataviz palette checker (CVD and contrast) on white and on slate-900.
const PALETTE = {
  light: { in: '#0891b2', out: '#4f46e5', grid: '#e2e8f0', axis: '#475569', bar: '#4f46e5' },
  dark: { in: '#0891b2', out: '#6366f1', grid: '#1e293b', axis: '#94a3b8', bar: '#6366f1' },
};

function useDark() {
  const [dark, setDark] = useState(() => document.documentElement.classList.contains('dark'));
  useEffect(() => {
    const obs = new MutationObserver(() => setDark(document.documentElement.classList.contains('dark')));
    obs.observe(document.documentElement, { attributes: true, attributeFilter: ['class'] });
    return () => obs.disconnect();
  }, []);
  return dark;
}

function ChartCard({ title, description, table, children }: { title: string; description: string; table: ReactNode; children: ReactNode }) {
  const [showTable, setShowTable] = useState(false);
  const id = useId();
  return (
    <section className="card" aria-labelledby={id}>
      <div className="mb-4 flex items-start justify-between gap-3">
        <div>
          <h2 id={id} className="text-base font-semibold">
            {title}
          </h2>
          <p className="muted text-xs">{description}</p>
        </div>
        <button type="button" className="btn btn-ghost min-h-8 px-3 py-1 text-xs" onClick={() => setShowTable(!showTable)} aria-pressed={showTable}>
          {showTable ? 'Show chart' : 'Show table'}
        </button>
      </div>
      {showTable ? <div className="max-h-72 overflow-auto">{table}</div> : children}
    </section>
  );
}

function Swatch({ color, label }: { color: string; label: string }) {
  return (
    <span className="flex items-center gap-1.5 text-xs text-slate-700 dark:text-slate-300">
      <span className="h-2.5 w-2.5 rounded-sm" style={{ background: color }} aria-hidden="true" />
      {label}
    </span>
  );
}

function MovementTooltip({ active, payload, label }: { active?: boolean; payload?: { payload: DayMovement }[]; label?: string }) {
  if (!active || !payload?.length || !label) return null;
  const d = payload[0].payload;
  return (
    <div className="rounded-card border border-slate-200 bg-white px-3 py-2 text-xs shadow-md dark:border-slate-700 dark:bg-slate-900">
      <p className="font-semibold text-slate-900 dark:text-white">{day(label)}</p>
      <p className="num mt-1">
        In: {inr(d.inValue)} <span className="muted">({d.inCount} receipts)</span>
      </p>
      <p className="num">
        Out: {inr(d.outValue)} <span className="muted">({d.outCount} issues)</span>
      </p>
    </div>
  );
}

export function MovementChart({ data }: { data: DayMovement[] }) {
  const c = PALETTE[useDark() ? 'dark' : 'light'];
  const totalIn = data.reduce((s, d) => s + d.inValue, 0);
  const totalOut = data.reduce((s, d) => s + d.outValue, 0);
  return (
    <ChartCard
      title="Stock in and out, last 30 days"
      description={`Value at cost: ${inrShort(totalIn)} received, ${inrShort(totalOut)} shipped or issued`}
      table={
        <table className="data-table">
          <thead>
            <tr>
              <th scope="col">Day</th>
              <th scope="col" className="text-right">In</th>
              <th scope="col" className="text-right">Out</th>
            </tr>
          </thead>
          <tbody>
            {data.map((d) => (
              <tr key={d.date}>
                <td>{day(d.date)}</td>
                <td className="num text-right">{inr(d.inValue)}</td>
                <td className="num text-right">{inr(d.outValue)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      }
    >
      <div className="mb-2 flex gap-4" aria-hidden="true">
        <Swatch color={c.in} label="Stock in" />
        <Swatch color={c.out} label="Stock out" />
      </div>
      <div className="h-64" role="img" aria-label={`Bar chart of daily stock value in and out over 30 days. Total in ${inr(totalIn)}, total out ${inr(totalOut)}.`}>
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={data} barGap={2} barCategoryGap="20%" margin={{ top: 4, right: 4, bottom: 0, left: 0 }}>
            <CartesianGrid vertical={false} stroke={c.grid} />
            <XAxis dataKey="date" tickFormatter={day} tick={{ fill: c.axis, fontSize: 11 }} tickLine={false} axisLine={{ stroke: c.grid }} interval="preserveStartEnd" minTickGap={24} />
            <YAxis tickFormatter={inrShort} tick={{ fill: c.axis, fontSize: 11 }} tickLine={false} axisLine={false} width={56} />
            <Tooltip content={<MovementTooltip />} cursor={{ fill: c.grid, opacity: 0.5 }} />
            <Bar dataKey="inValue" name="Stock in" fill={c.in} radius={[4, 4, 0, 0]} maxBarSize={10} isAnimationActive={false} />
            <Bar dataKey="outValue" name="Stock out" fill={c.out} radius={[4, 4, 0, 0]} maxBarSize={10} isAnimationActive={false} />
          </BarChart>
        </ResponsiveContainer>
      </div>
    </ChartCard>
  );
}

export function CategoryChart({ data }: { data: DashboardStats['stockByCategory'] }) {
  const c = PALETTE[useDark() ? 'dark' : 'light'];
  const total = data.reduce((s, d) => s + d.value, 0);
  return (
    <ChartCard
      title="Stock value by category"
      description={`${inrShort(total)} at cost across ${data.length} categories`}
      table={
        <table className="data-table">
          <thead>
            <tr>
              <th scope="col">Category</th>
              <th scope="col" className="text-right">Value</th>
              <th scope="col" className="text-right">Share</th>
            </tr>
          </thead>
          <tbody>
            {data.map((d) => (
              <tr key={d.category}>
                <td>{d.category}</td>
                <td className="num text-right">{inr(d.value)}</td>
                <td className="num text-right">{total ? Math.round((100 * d.value) / total) : 0}%</td>
              </tr>
            ))}
          </tbody>
        </table>
      }
    >
      <ul className="space-y-2.5" aria-label="Stock value by category">
        {data.map((d) => (
          <li key={d.category} className="text-sm">
            <div className="flex justify-between gap-2">
              <span className="truncate">{d.category}</span>
              <span className="num shrink-0 font-medium text-slate-900 dark:text-white">{inrShort(d.value)}</span>
            </div>
            <div className="mt-1 h-2 rounded-full bg-slate-100 dark:bg-slate-800" aria-hidden="true">
              <div className="h-2 rounded-full" style={{ width: `${Math.max(1, (100 * d.value) / (data[0]?.value || 1))}%`, background: c.bar }} />
            </div>
          </li>
        ))}
      </ul>
    </ChartCard>
  );
}
