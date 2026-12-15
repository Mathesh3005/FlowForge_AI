import { useQuery } from "@tanstack/react-query";
import {
  Activity,
  ArrowRight,
  BadgeCheck,
  Building2,
  CircleAlert,
  Clock3,
  Plus,
  Workflow,
  type LucideIcon,
} from "lucide-react";
import { Link, useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import {
  Badge,
  EmptyState,
  ErrorState,
  Select,
  Table,
  type TableColumn,
} from "../components/ui";
import {
  executionStatuses,
  getDashboardWorkflows,
  getExecutionStatusCounts,
  getPendingApprovalCount,
  type ExecutionStatus,
  type ExecutionStatusCount,
  type WorkflowSummary,
  type WorkflowStatus,
} from "../lib/dashboard-api";
import { getApiErrorResponse } from "../lib/api-errors";

const dashboardPermissions = {
  workflows: "WORKFLOW_READ",
  createWorkflows: "WORKFLOW_CREATE",
  executions: "WORKFLOW_RUN_READ",
  approvals: "APPROVAL_TASK_READ",
} as const;

const executionStatusLabels: Record<ExecutionStatus, string> = {
  PENDING: "Pending",
  RUNNING: "Running",
  WAITING_FOR_APPROVAL: "Waiting for approval",
  COMPLETED: "Completed",
  FAILED: "Failed",
  CANCELLED: "Cancelled",
};

const activeExecutionStatuses: ExecutionStatus[] = [
  "PENDING",
  "RUNNING",
  "WAITING_FOR_APPROVAL",
];

function formatStatus(status: string) {
  return status
    .split("_")
    .map((word) => word.charAt(0) + word.slice(1).toLowerCase())
    .join(" ");
}

function formatDate(value: string) {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "Time unavailable";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
}

function workflowHref(workflowId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/workflows/${encodeURIComponent(workflowId)}?${query.toString()}`;
}

function tenantHref(path: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `${path}?${query.toString()}`;
}

function workflowStatusTone(
  status: WorkflowStatus,
): "neutral" | "green" | "amber" {
  if (status === "PUBLISHED") return "green";
  if (status === "DRAFT") return "amber";
  return "neutral";
}

function getDashboardErrorMessage(error: unknown) {
  const response = getApiErrorResponse(error);
  if (response?.status === 403) {
    return "Your current workspace membership does not allow access to this data.";
  }
  if (response && response.status >= 500) {
    return "Dashboard data is temporarily unavailable. Try again shortly.";
  }
  return "Dashboard data could not be loaded. Please try again.";
}

function DashboardQueryError({
  title,
  error,
  onRetry,
}: {
  title: string;
  error: unknown;
  onRetry: () => void;
}) {
  return (
    <ErrorState
      description={getDashboardErrorMessage(error)}
      onRetry={onRetry}
      title={title}
    />
  );
}

function MetricCard({
  title,
  description,
  value,
  icon: Icon,
  loading,
  permitted,
  failed,
}: {
  title: string;
  description: string;
  value?: number;
  icon: LucideIcon;
  loading: boolean;
  permitted: boolean;
  failed: boolean;
}) {
  return (
    <article className="rounded-panel border border-border-subtle bg-surface p-4 shadow-card transition-colors duration-150 hover:border-border-strong sm:p-5">
      <div className="flex items-start justify-between gap-3">
        <div className="grid size-9 shrink-0 place-items-center rounded-control border border-border-subtle bg-surface-raised text-accent-primary">
          <Icon aria-hidden="true" size={17} strokeWidth={1.8} />
        </div>
        {failed && (
          <CircleAlert
            aria-label={`Unable to load ${title}`}
            className="mt-1 text-red-600"
            role="img"
            size={17}
          />
        )}
      </div>
      <h2 className="mt-4 text-sm font-medium text-text-secondary">{title}</h2>
      {loading ? (
        <div
          aria-label={`Loading ${title}`}
          className="mt-2 h-9 w-20 animate-pulse rounded bg-surface-hover"
          role="status"
        />
      ) : (
        <p className="mt-1 text-3xl font-semibold tracking-tight text-text-primary tabular-nums">
          {permitted && !failed ? (value?.toLocaleString() ?? "—") : "—"}
        </p>
      )}
      <p className="mt-2 text-xs leading-5 text-slate-500">
        {!permitted
          ? "Not available for this membership"
          : failed
            ? "Could not load this metric"
            : description}
      </p>
    </article>
  );
}

function PanelPermissionNotice({ permission }: { permission: string }) {
  return (
    <div
      className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
      role="note"
    >
      This membership does not include {permission} access.
    </div>
  );
}

function WorkflowActivitySkeleton() {
  return (
    <div
      aria-label="Loading workflow activity"
      className="animate-pulse space-y-4 rounded-panel border border-border-subtle bg-surface p-5"
      role="status"
    >
      {[0, 1, 2].map((item) => (
        <div className="flex items-center justify-between gap-4" key={item}>
          <div className="h-4 w-40 rounded bg-surface-hover" />
          <div className="h-4 w-24 rounded bg-surface-hover" />
        </div>
      ))}
    </div>
  );
}

function StatusDistributionSkeleton() {
  return (
    <div
      aria-label="Loading execution overview"
      className="space-y-5 rounded-panel border border-border-subtle bg-surface p-5"
      role="status"
    >
      {executionStatuses.slice(0, 4).map((status) => (
        <div aria-hidden="true" className="animate-pulse space-y-2" key={status}>
          <div className="flex justify-between gap-4">
            <div className="h-4 w-28 rounded bg-surface-hover" />
            <div className="h-4 w-8 rounded bg-surface-hover" />
          </div>
          <div className="h-2 rounded-full bg-surface-hover" />
        </div>
      ))}
    </div>
  );
}

function StatusDistribution({
  counts,
}: {
  counts: ExecutionStatusCount[];
}) {
  const total = counts.reduce((sum, item) => sum + item.count, 0);
  if (total === 0) {
    return (
      <EmptyState
        description="Execution statuses will appear here after workflow runs are recorded."
        title="No executions yet"
      />
    );
  }

  const barColor: Record<ExecutionStatus, string> = {
    PENDING: "bg-amber-400",
    RUNNING: "bg-blue-500",
    WAITING_FOR_APPROVAL: "bg-violet-500",
    COMPLETED: "bg-emerald-500",
    FAILED: "bg-red-500",
    CANCELLED: "bg-slate-400",
  };

  return (
    <div aria-label="Execution status distribution" className="space-y-4">
      {counts.map(({ status, count }) => {
        const percentage = (count / total) * 100;
        return (
          <div className="space-y-1.5" key={status}>
            <div className="flex items-center justify-between gap-4 text-sm">
              <span className="text-text-secondary">
                {executionStatusLabels[status]}
              </span>
              <span className="font-medium tabular-nums text-text-primary">
                {count.toLocaleString()}
              </span>
            </div>
            <div
              aria-label={`${executionStatusLabels[status]} executions`}
              aria-valuemax={100}
              aria-valuemin={0}
              aria-valuenow={percentage}
              className="h-2 overflow-hidden rounded-full bg-surface-hover"
              role="progressbar"
            >
              <div
                className={`h-full rounded-full ${barColor[status]}`}
                style={{ width: `${percentage}%` }}
              />
            </div>
          </div>
        );
      })}
    </div>
  );
}

function createWorkflowColumns(tenantId: string): TableColumn<WorkflowSummary>[] {
  return [
    {
      key: "workflow",
      header: "Workflow",
      render: (workflow) => (
        <Link
          className="font-medium text-text-primary transition-colors hover:text-brand-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
          to={workflowHref(workflow.id, tenantId)}
        >
          {workflow.name}
        </Link>
      ),
    },
    {
      key: "status",
      header: "Status",
      render: (workflow) => (
        <Badge tone={workflowStatusTone(workflow.status)}>
          {formatStatus(workflow.status)}
        </Badge>
      ),
    },
    {
      key: "updated",
      header: "Last updated",
      render: (workflow) => (
        <time
          className="whitespace-nowrap text-slate-500"
          dateTime={workflow.updatedAt}
        >
          {formatDate(workflow.updatedAt)}
        </time>
      ),
    },
  ];
}

export function DashboardPage() {
  const { currentUser } = useAuth();
  const activeMemberships = (currentUser?.memberships ?? []).filter(
    (membership) => membership.status === "ACTIVE",
  );
  const [searchParams, setSearchParams] = useSearchParams();
  const requestedTenantId = searchParams.get("tenantId");
  const selectedMembership = requestedTenantId
    ? activeMemberships.find(
        (membership) => membership.tenantId === requestedTenantId,
      )
    : activeMemberships[0];
  const tenantId = selectedMembership?.tenantId;
  const permissions = selectedMembership?.permissions ?? [];
  const canCreateWorkflows = permissions.includes(
    dashboardPermissions.createWorkflows,
  );
  const canReadWorkflows = permissions.includes(dashboardPermissions.workflows);
  const canReadExecutions = permissions.includes(
    dashboardPermissions.executions,
  );
  const canReadApprovals = permissions.includes(dashboardPermissions.approvals);

  const workflowsQuery = useQuery({
    queryKey: ["dashboard", tenantId, "workflows"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return getDashboardWorkflows(tenantId);
    },
    enabled: Boolean(tenantId && canReadWorkflows),
    retry: false,
  });
  const executionsQuery = useQuery({
    queryKey: ["dashboard", tenantId, "executions"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return getExecutionStatusCounts(tenantId);
    },
    enabled: Boolean(tenantId && canReadExecutions),
    retry: false,
  });
  const approvalsQuery = useQuery({
    queryKey: ["dashboard", tenantId, "approvals"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return getPendingApprovalCount(tenantId);
    },
    enabled: Boolean(tenantId && canReadApprovals),
    retry: false,
  });

  if (activeMemberships.length === 0) {
    return (
      <section>
        <h1 className="text-2xl font-semibold tracking-tight text-text-primary">
          Dashboard
        </h1>
        <EmptyState
          description="Your account does not currently have an active workspace membership."
          title="No active workspace"
        />
      </section>
    );
  }

  if (!selectedMembership) {
    return (
      <section>
        <h1 className="text-2xl font-semibold tracking-tight text-text-primary">
          Dashboard
        </h1>
        <EmptyState
          description="This workspace is not available to your account. Choose an active workspace to continue."
          title="Workspace unavailable"
        />
      </section>
    );
  }

  const selectedTenantId = selectedMembership.tenantId;
  const displayName = currentUser?.displayName.trim();
  const firstName = displayName ? displayName.split(/\s+/)[0] : "there";
  const executionCounts = executionsQuery.data ?? [];
  const activeExecutionCount = executionCounts
    .filter(({ status }) => activeExecutionStatuses.includes(status))
    .reduce((sum, { count }) => sum + count, 0);
  const workflowHrefForTenant = tenantHref("/workflows", selectedTenantId);
  const executionHrefForTenant = tenantHref("/executions", selectedTenantId);
  const workflowActivityColumns = createWorkflowColumns(selectedTenantId);

  return (
    <section className="space-y-7">
      <header className="flex flex-col gap-5 border-b border-border-subtle pb-6 sm:flex-row sm:items-end sm:justify-between">
        <div className="max-w-2xl">
          <p className="text-sm font-medium text-accent-secondary">
            Workspace overview
          </p>
          <h1 className="mt-2 text-2xl font-semibold tracking-tight text-text-primary sm:text-3xl">
            Welcome back, {firstName}
          </h1>
          <p className="mt-2 text-sm leading-6 text-slate-500">
            A live overview of workflow activity, executions, and approvals in
            your workspace.
          </p>
        </div>
        {activeMemberships.length > 1 ? (
          <div className="w-full sm:max-w-xs">
            <Select
              label="Workspace"
              onChange={(event) => {
                const nextSearchParams = new URLSearchParams(searchParams);
                nextSearchParams.set("tenantId", event.target.value);
                setSearchParams(nextSearchParams, { replace: true });
              }}
              options={activeMemberships.map((membership) => ({
                label: membership.tenantName,
                value: membership.tenantId,
              }))}
              value={tenantId}
            />
          </div>
        ) : (
          <div className="flex w-full items-center gap-3 rounded-panel border border-border-subtle bg-surface px-4 py-3 sm:w-auto sm:min-w-56">
            <span className="grid size-9 shrink-0 place-items-center rounded-control border border-border-subtle bg-surface-raised text-text-secondary">
              <Building2 aria-hidden="true" size={17} />
            </span>
            <div className="min-w-0">
              <p className="text-[11px] font-medium uppercase tracking-wide text-slate-500">
                Current workspace
              </p>
              <p className="truncate text-sm font-medium text-text-primary">
                {selectedMembership.tenantName}
              </p>
            </div>
          </div>
        )}
      </header>

      <div
        className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4 xl:gap-4"
        data-testid="dashboard-overview-grid"
      >
        <MetricCard
          description="Across all workflow definitions"
          failed={workflowsQuery.isError}
          icon={Workflow}
          loading={canReadWorkflows && workflowsQuery.isLoading}
          permitted={canReadWorkflows}
          title="Total workflows"
          value={workflowsQuery.data?.total}
        />
        <MetricCard
          description="Published and available for execution"
          failed={workflowsQuery.isError}
          icon={BadgeCheck}
          loading={canReadWorkflows && workflowsQuery.isLoading}
          permitted={canReadWorkflows}
          title="Published workflows"
          value={workflowsQuery.data?.published}
        />
        <MetricCard
          description="Pending, running, or awaiting approval"
          failed={executionsQuery.isError}
          icon={Activity}
          loading={canReadExecutions && executionsQuery.isLoading}
          permitted={canReadExecutions}
          title="Active executions"
          value={activeExecutionCount}
        />
        <MetricCard
          description="Waiting for your decision"
          failed={approvalsQuery.isError}
          icon={Clock3}
          loading={canReadApprovals && approvalsQuery.isLoading}
          permitted={canReadApprovals}
          title="Pending approvals"
          value={approvalsQuery.data}
        />
      </div>

      <div className="grid grid-cols-1 gap-5 xl:grid-cols-5 xl:gap-6">
        <section
          aria-labelledby="workflow-activity-title"
          className="min-w-0 space-y-4 xl:col-span-3"
        >
          <div>
            <h2
              className="text-base font-semibold text-text-primary"
              id="workflow-activity-title"
            >
              Workflow activity
            </h2>
            <p className="mt-1 text-sm text-slate-500">
              Recently updated workflow definitions.
            </p>
          </div>
          {!canReadWorkflows ? (
            <PanelPermissionNotice permission={dashboardPermissions.workflows} />
          ) : workflowsQuery.isError ? (
            <DashboardQueryError
              error={workflowsQuery.error}
              onRetry={() => void workflowsQuery.refetch()}
              title="Workflow activity unavailable"
            />
          ) : workflowsQuery.isLoading ? (
            <WorkflowActivitySkeleton />
          ) : workflowsQuery.data?.recent.length ? (
            <Table
              columns={workflowActivityColumns}
              rowKey={(workflow) => workflow.id}
              rows={workflowsQuery.data.recent}
            />
          ) : (
            <div className="rounded-panel border border-border-subtle bg-surface">
              <EmptyState
                description="Workflows will appear here as your team creates and updates them."
                title="No workflow activity yet"
              />
              {(canCreateWorkflows || canReadWorkflows) && (
                <div className="pb-5 text-center">
                  <Link
                    className="inline-flex min-h-9 items-center gap-2 rounded-control border border-border-strong px-3 text-sm font-medium text-text-primary transition-colors hover:bg-surface-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
                    to={workflowHrefForTenant}
                  >
                    {canCreateWorkflows ? "Create a workflow" : "Browse workflows"}
                    <ArrowRight aria-hidden="true" size={15} />
                  </Link>
                </div>
              )}
            </div>
          )}
        </section>

        <section
          aria-labelledby="execution-overview-title"
          className="min-w-0 space-y-4 xl:col-span-2"
        >
          <div>
            <h2
              className="text-base font-semibold text-text-primary"
              id="execution-overview-title"
            >
              Execution overview
            </h2>
            <p className="mt-1 text-sm text-slate-500">
              Distribution across supported execution statuses.
            </p>
          </div>
          {!canReadExecutions ? (
            <PanelPermissionNotice permission={dashboardPermissions.executions} />
          ) : executionsQuery.isError ? (
            <DashboardQueryError
              error={executionsQuery.error}
              onRetry={() => void executionsQuery.refetch()}
              title="Execution overview unavailable"
            />
          ) : executionsQuery.isLoading ? (
            <StatusDistributionSkeleton />
          ) : (
            <div className="rounded-panel border border-border-subtle bg-surface p-4 shadow-card sm:p-5">
              <StatusDistribution counts={executionCounts} />
              {executionCounts.every(({ count }) => count === 0) && (
                <div className="mt-2 text-center">
                  <Link
                    className="inline-flex min-h-9 items-center gap-2 rounded-control px-3 text-sm font-medium text-brand-700 transition-colors hover:bg-surface-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
                    to={executionHrefForTenant}
                  >
                    View execution history
                    <ArrowRight aria-hidden="true" size={15} />
                  </Link>
                </div>
              )}
            </div>
          )}
        </section>
      </div>

      {canReadApprovals && approvalsQuery.isError && (
        <DashboardQueryError
          error={approvalsQuery.error}
          onRetry={() => void approvalsQuery.refetch()}
          title="Pending approval count unavailable"
        />
      )}

      <section
        aria-labelledby="quick-actions-title"
        className="rounded-panel border border-border-subtle bg-surface p-5 shadow-card sm:p-6"
      >
        <div className="mb-4">
          <h2
            className="text-base font-semibold text-text-primary"
            id="quick-actions-title"
          >
            Quick actions
          </h2>
          <p className="mt-1 text-sm text-slate-500">
            Go directly to a workspace task.
          </p>
        </div>
        <div className="flex flex-wrap gap-2.5">
          {canCreateWorkflows && (
            <Link
              className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control bg-brand-600 px-4 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
              to={workflowHrefForTenant}
            >
              <Plus aria-hidden="true" size={16} />
              Create workflow
            </Link>
          )}
          {canReadWorkflows && (
            <Link
              className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control border border-border-strong bg-surface-raised px-4 text-sm font-medium text-text-primary transition-colors hover:bg-surface-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
              to={workflowHrefForTenant}
            >
              <Workflow aria-hidden="true" size={16} />
              View workflows
            </Link>
          )}
          {canReadExecutions && (
            <Link
              className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control border border-border-strong bg-surface-raised px-4 text-sm font-medium text-text-primary transition-colors hover:bg-surface-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
              to={executionHrefForTenant}
            >
              <Activity aria-hidden="true" size={16} />
              View executions
            </Link>
          )}
          {canReadApprovals && (
            <Link
              className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control border border-border-strong bg-surface-raised px-4 text-sm font-medium text-text-primary transition-colors hover:bg-surface-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
              to={tenantHref("/approvals", selectedTenantId)}
            >
              <BadgeCheck aria-hidden="true" size={16} />
              Review approvals
            </Link>
          )}
        </div>
      </section>
    </section>
  );
}
