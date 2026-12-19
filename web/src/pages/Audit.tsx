import { ErrorState, PageHeader, Pagination, SkeletonRows } from '../components/ui';
import { query } from '../lib/api';
import { dateTime, titleCase } from '../lib/format';
import type { AuditEntry, Page } from '../lib/types';
import { useApi } from '../lib/useApi';
import { useFilters } from '../lib/useFilters';

const ENTITY_TYPES: [string, string][] = [
  ['Product', 'Products'],
  ['PurchaseOrder', 'Purchase orders'],
  ['SalesOrder', 'Sales orders'],
  ['User', 'Users and sign-ins'],
  ['Category', 'Categories'],
  ['Supplier', 'Suppliers'],
  ['Warehouse', 'Stores'],
];

export default function Audit() {
  const [params, set] = useFilters();
  const entityType = params.get('entityType') ?? '';
  const page = Number(params.get('page') ?? 0);
  const { data, error, reload } = useApi<Page<AuditEntry>>(`/api/audit${query({ entityType, page, size: 25 })}`);

  return (
    <>
      <PageHeader title="Audit log" description="Who changed what and when: sign-ins, product edits, order steps and stock adjustments." />
      <div className="mb-4 max-w-xs">
        <label htmlFor="entity" className="sr-only">
          Record type
        </label>
        <select id="entity" className="field" value={entityType} onChange={(e) => set({ entityType: e.target.value || null })}>
          <option value="">All record types</option>
          {ENTITY_TYPES.map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </div>
      {error ? (
        <ErrorState error={error} onRetry={reload} />
      ) : (
        <div className="card overflow-x-auto p-0">
          <table className="data-table">
            <caption className="sr-only">Audit log</caption>
            <thead>
              <tr>
                <th scope="col">When</th>
                <th scope="col">Action</th>
                <th scope="col" className="hidden sm:table-cell">
                  By
                </th>
                <th scope="col" className="hidden md:table-cell">
                  Details
                </th>
              </tr>
            </thead>
            {!data ? (
              <SkeletonRows cols={4} />
            ) : (
              <tbody>
                {data.content.map((a) => (
                  <tr key={a.id}>
                    <td className="whitespace-nowrap">{dateTime(a.createdAt)}</td>
                    <td>
                      <span className="font-medium text-slate-900 dark:text-white">{titleCase(a.action)}</span>
                      <span className="muted block text-xs">
                        {a.entityType.replace(/([a-z])([A-Z])/g, '$1 $2')}
                        {a.entityId ? ` #${a.entityId}` : ''}
                      </span>
                    </td>
                    <td className="hidden sm:table-cell">{a.actorEmail ?? 'system'}</td>
                    <td className="muted hidden max-w-md truncate md:table-cell">{a.details ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            )}
          </table>
        </div>
      )}
      {data && <Pagination page={data.page} totalPages={data.totalPages} total={data.totalElements} label="entries" onChange={(p) => set({ page: p ? String(p) : null })} />}
    </>
  );
}
