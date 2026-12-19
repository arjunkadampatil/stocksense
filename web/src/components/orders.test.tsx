import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it, vi } from 'vitest';
import { draftLine, toLineRequests } from '../lib/orderLines';
import type { Product } from '../lib/types';
import { ConfirmButton, LinesEditor, LinesTable } from './orders';

const bolt = { id: 7, sku: 'BLT-M10x40', name: 'Hex bolt', unit: 'BOX', unitCost: 410, sellingPrice: 520 } as Product;

function Editor() {
  const [lines, setLines] = useState([draftLine(bolt, '2', '410')]);
  return <LinesEditor lines={lines} onChange={setLines} priceOf={(p) => p.unitCost} priceLabel="Unit cost" />;
}

describe('order components', () => {
  it('totals the lines as they are edited and keeps at least one line', async () => {
    render(<Editor />);
    expect(screen.getByText('₹820.00')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Remove line 1' })).toBeDisabled();

    await userEvent.clear(screen.getByLabelText('Quantity'));
    await userEvent.type(screen.getByLabelText('Quantity'), '3');
    expect(screen.getByText('₹1,230.00')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: '+ Add line' }));
    expect(screen.getByLabelText('Product 2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Remove line 1' })).toBeEnabled();
  });

  it('sends only lines with a product, and a blank price as null', () => {
    expect(toLineRequests([draftLine(bolt, '5', ''), draftLine()])).toEqual([{ productId: 7, quantity: 5, unitPrice: null }]);
  });

  it('asks for a second click before acting', async () => {
    const onConfirm = vi.fn(() => Promise.resolve());
    render(
      <ConfirmButton confirmLabel="Yes, cancel order" onConfirm={onConfirm} danger>
        Cancel order
      </ConfirmButton>,
    );
    await userEvent.click(screen.getByRole('button', { name: 'Cancel order' }));
    expect(onConfirm).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole('button', { name: 'Back' }));
    await userEvent.click(screen.getByRole('button', { name: 'Cancel order' }));
    await userEvent.click(screen.getByRole('button', { name: 'Yes, cancel order' }));
    expect(onConfirm).toHaveBeenCalledOnce();
  });

  it('lists order lines with links to the products', () => {
    render(
      <MemoryRouter>
        <LinesTable
          lines={[{ id: 1, productId: 7, sku: 'BLT-M10x40', productName: 'Hex bolt', unit: 'BOX', quantity: 2, unitPrice: 410, lineTotal: 820 }]}
          total={820}
        />
      </MemoryRouter>,
    );
    expect(screen.getByRole('link', { name: 'Hex bolt' })).toHaveAttribute('href', '/products/7');
    expect(screen.getByText('2 boxes')).toBeInTheDocument();
    expect(screen.getAllByText('₹820')).toHaveLength(2);
  });
});
