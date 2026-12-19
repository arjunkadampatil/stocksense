const ZONE = 'Asia/Kolkata';

const inrFull = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 0 });
const inrPaise = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', minimumFractionDigits: 2 });
const qtyFmt = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 3 });
const dateFmt = new Intl.DateTimeFormat('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: ZONE });
const dateTimeFmt = new Intl.DateTimeFormat('en-IN', {
  day: 'numeric',
  month: 'short',
  hour: 'numeric',
  minute: '2-digit',
  timeZone: ZONE,
});
const dayFmt = new Intl.DateTimeFormat('en-IN', { day: 'numeric', month: 'short', timeZone: 'UTC' });

/** ₹12,34,567 with Indian digit grouping. */
export function inr(n: number): string {
  return inrFull.format(n);
}

export function inrExact(n: number): string {
  return inrPaise.format(n);
}

/** Short money for tiles and axes: ₹1.24 Cr, ₹49.4 L, ₹86.5k. */
export function inrShort(n: number): string {
  const abs = Math.abs(n);
  if (abs >= 1e7) return `₹${trim(n / 1e7, 2)} Cr`;
  if (abs >= 1e5) return `₹${trim(n / 1e5, 1)} L`;
  if (abs >= 1e3) return `₹${trim(n / 1e3, 1)}k`;
  return inrFull.format(n);
}

function trim(n: number, digits: number): string {
  return Number(n.toFixed(digits)).toString();
}

export function qty(n: number, unit?: string): string {
  const s = qtyFmt.format(n);
  return unit ? `${s} ${unitLabel(unit, n)}` : s;
}

const UNIT_LABELS: Record<string, [string, string]> = {
  PCS: ['pc', 'pcs'],
  KG: ['kg', 'kg'],
  METRE: ['m', 'm'],
  SHEET: ['sheet', 'sheets'],
  LENGTH: ['length', 'lengths'],
  BOX: ['box', 'boxes'],
  LITRE: ['litre', 'litres'],
  SET: ['set', 'sets'],
};

export function unitLabel(unit: string, n = 2): string {
  const [one, many] = UNIT_LABELS[unit] ?? [unit.toLowerCase(), unit.toLowerCase()];
  return Math.abs(n) === 1 ? one : many;
}

export function date(iso?: string): string {
  return iso ? dateFmt.format(new Date(iso.length === 10 ? `${iso}T00:00:00+05:30` : iso)) : '—';
}

export function dateTime(iso?: string): string {
  return iso ? dateTimeFmt.format(new Date(iso)) : '—';
}

/** "12 Dec" for a yyyy-mm-dd day key (already a local date, so no zone shift). */
export function day(isoDate: string): string {
  return dayFmt.format(new Date(`${isoDate}T00:00:00Z`));
}

export function titleCase(s: string): string {
  return s.charAt(0) + s.slice(1).toLowerCase().replace(/_/g, ' ');
}
