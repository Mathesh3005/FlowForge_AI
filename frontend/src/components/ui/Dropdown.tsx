import { ChevronDown } from "lucide-react";
import { useState, type ReactNode } from "react";

export interface DropdownItem {
  label: string;
  onSelect: () => void;
  destructive?: boolean;
}

interface DropdownProps {
  label: ReactNode;
  items: DropdownItem[];
}

export function Dropdown({ label, items }: DropdownProps) {
  const [open, setOpen] = useState(false);

  return (
    <div className="relative">
      <button
        aria-expanded={open}
        className="inline-flex min-h-9 items-center gap-2 rounded-control px-2 text-sm font-medium text-slate-700 hover:bg-slate-100"
        onClick={() => setOpen((value) => !value)}
        type="button"
      >
        {label}
        <ChevronDown aria-hidden="true" size={15} />
      </button>
      {open && (
        <>
          <button
            aria-label="Close menu"
            className="fixed inset-0 z-10 cursor-default"
            onClick={() => setOpen(false)}
            type="button"
          />
          <div
            className="absolute right-0 z-20 mt-2 min-w-48 rounded-panel border border-slate-200 bg-white p-1 shadow-popover"
            role="menu"
          >
            {items.map((item) => (
              <button
                className={`block w-full rounded px-3 py-2 text-left text-sm hover:bg-slate-50 ${item.destructive ? "text-red-600" : "text-slate-700"}`}
                key={item.label}
                onClick={() => {
                  setOpen(false);
                  item.onSelect();
                }}
                role="menuitem"
                type="button"
              >
                {item.label}
              </button>
            ))}
          </div>
        </>
      )}
    </div>
  );
}
