import type { LucideIcon } from "lucide-react";
import { EmptyState } from "../components/ui";

interface PagePlaceholderProps {
  title: string;
  description: string;
  icon: LucideIcon;
}

export function PagePlaceholder({
  title,
  description,
  icon: Icon,
}: PagePlaceholderProps) {
  return (
    <section aria-label={title} className="space-y-5">
      <div className="rounded-panel border border-slate-200 bg-white p-5 shadow-card sm:p-6">
        <div className="flex items-start gap-4">
          <span className="grid size-10 shrink-0 place-items-center rounded-control bg-brand-50 text-brand-600">
            <Icon aria-hidden="true" size={20} />
          </span>
          <div>
            <h2 className="text-base font-semibold text-slate-900">{title}</h2>
            <p className="mt-1 max-w-2xl text-sm leading-6 text-slate-600">
              {description}
            </p>
          </div>
        </div>
      </div>
      <div className="rounded-panel border border-slate-200 bg-white shadow-card">
        <EmptyState
          title="Nothing to show yet"
          description="This area is ready for live workspace data when its API integration is available."
        />
      </div>
    </section>
  );
}
