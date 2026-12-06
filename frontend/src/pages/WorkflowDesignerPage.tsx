import { Blocks } from "lucide-react";
import { Link } from "react-router-dom";
import { EmptyState } from "../components/ui";

export function WorkflowDesignerPage() {
  return (
    <section className="space-y-5">
      <header className="rounded-panel border border-slate-200 bg-white p-5 shadow-card sm:p-6">
        <div className="flex items-center gap-3">
          <span className="grid size-10 place-items-center rounded-control bg-brand-50 text-brand-700">
            <Blocks aria-hidden="true" size={20} />
          </span>
          <div>
            <h2 className="text-xl font-semibold text-slate-900">
              Workflow designer
            </h2>
            <p className="mt-1 text-sm text-slate-600">
              Open a draft from its workflow details to edit it on the visual
              canvas.
            </p>
          </div>
        </div>
      </header>
      <div className="rounded-panel border border-slate-200 bg-white shadow-card">
        <EmptyState
          description="Create a workflow or open an existing draft. Published and retired versions remain read-only."
          title="Choose a workflow draft"
        />
        <div className="pb-6 text-center">
          <Link
            className="inline-flex min-h-10 items-center rounded-control bg-brand-600 px-4 text-sm font-medium text-white shadow-sm hover:bg-brand-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
            to="/workflows"
          >
            Browse workflows
          </Link>
        </div>
      </div>
    </section>
  );
}
