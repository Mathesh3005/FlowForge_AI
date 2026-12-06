import type { ReactNode } from "react";
import { EmptyState } from "./feedback";

export interface TableColumn<T> {
  key: string;
  header: string;
  render: (row: T) => ReactNode;
  className?: string;
}

interface TableProps<T> {
  columns: TableColumn<T>[];
  rows: T[];
  rowKey: (row: T) => string;
  emptyTitle?: string;
  emptyDescription?: string;
}

export function Table<T>({
  columns,
  rows,
  rowKey,
  emptyTitle = "No records yet",
  emptyDescription = "Records will appear here when available.",
}: TableProps<T>) {
  if (rows.length === 0) {
    return (
      <div className="rounded-panel border border-slate-200 bg-white">
        <EmptyState title={emptyTitle} description={emptyDescription} />
      </div>
    );
  }

  return (
    <div className="overflow-x-auto rounded-panel border border-slate-200 bg-white">
      <table className="min-w-full divide-y divide-slate-200 text-left text-sm">
        <thead className="bg-slate-50 text-xs font-semibold uppercase tracking-wide text-slate-500">
          <tr>
            {columns.map((column) => (
              <th
                className={`px-5 py-3 ${column.className ?? ""}`}
                key={column.key}
                scope="col"
              >
                {column.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100 bg-white">
          {rows.map((row) => (
            <tr className="hover:bg-slate-50/70" key={rowKey(row)}>
              {columns.map((column) => (
                <td
                  className={`px-5 py-3.5 text-slate-700 ${column.className ?? ""}`}
                  key={column.key}
                >
                  {column.render(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
