import { describe, expect, it } from 'vitest';
import { date, day, inr, inrShort, qty, titleCase, unitLabel } from './format';

describe('format', () => {
  it('groups rupees the Indian way', () => {
    expect(inr(4943823)).toBe('₹49,43,823');
  });

  it('shortens large amounts to lakh and crore', () => {
    expect(inrShort(4943823)).toBe('₹49.4 L');
    expect(inrShort(12_400_000)).toBe('₹1.24 Cr');
    expect(inrShort(57_900)).toBe('₹57.9k');
    expect(inrShort(950)).toBe('₹950');
  });

  it('writes quantities with singular and plural units', () => {
    expect(qty(1, 'BOX')).toBe('1 box');
    expect(qty(24, 'BOX')).toBe('24 boxes');
    expect(qty(12.5, 'KG')).toBe('12.5 kg');
    expect(qty(1500)).toBe('1,500');
    expect(unitLabel('UNKNOWN')).toBe('unknown');
  });

  it('shows dates in India time and handles missing values', () => {
    expect(date('2026-12-18T20:00:00Z')).toBe('19 Dec 2026');
    expect(date('2026-03-05')).toBe('5 Mar 2026');
    expect(date(undefined)).toBe('—');
    expect(day('2026-12-01')).toBe('1 Dec');
  });

  it('turns enum names into words', () => {
    expect(titleCase('PURCHASE_ORDER')).toBe('Purchase order');
  });
});
