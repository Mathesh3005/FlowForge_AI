import { useQuery } from "@tanstack/react-query";
import {
  Activity,
  BadgeCheck,
  CircleAlert,
  Plus,
  Workflow,
} from "lucide-react";
import { useMemo } from "react";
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
  getDashboardExecutions,
  getDashboardWorkflows,
  getPendingApprovalCount,
  type ExecutionStatus,
  type WorkflowInstanceSummary,
  type WorkflowSummary,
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

interface ActivityEntry {
  id: string;
  title: string;
  status: string;
  occurredAt: string;
  to: string;
}

function getStatusTone(status: string) {
  if (status === "FAILED") return "red";
  if (status === "PUBLISHED" || status === "COMPLETED") return "green";
  if (status === "RUNNING") return "blue";
  if (status === "PENDING" || status === "WAITING_FOR_APPROVAL") return "amber";
  return "neutral";
}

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

function createActivityEntries(
  workflows: WorkflowSummary[],
  executions: WorkflowInstanceSummary[],
  tenantId?: string,
): ActivityEntry[] {
  const tenantSearch = tenantId ? `?tenantId=${encodeURIComponent(tenantId)}` : "";
  const workflowEntries = workflows.map((workflow) => ({
    id: `workflow-${workflow.id}`,
    title: workflow.name,
    status: workflow.status,
    occurredAt: workflow.updatedAt,
    to: `/workflows${tenantSearch}`,
  }));
  const executionEntries = executions.map((execution) => ({
    id: `execution-${execution.id}`,
    title: `Workflow run ${execution.id.slice(0, 8)}`,
    status: execution.status,
    occurredAt: execution.createdAt,
    to: `/executions${tenantSearch}`,
  }));

  return [...workflowEntries, ...executionEntries].sort(
    (left, right) =>
      new Date(right.occurredAt).getTime() -
      new Date(left.occurredAt).getTime(),
  );
}

function MetricCard({
  title,
  description,
  value,
  loading,
  permitted,
  failed,
}: {
  title: string;
  description: string;
  value?: number;
  loading: boolean;
  permitted: boolean;
  failed: boolean;
}) {
  return (
    <article className="rounded-panel border border-slate-200 bg-white p-5 shadow-card">
      <div className="flex items-start justify-between gap-3">
        <h2 className="text-sm font-medium text-slate-600">{title}</h2>
        {loading ? (
          <span
            aria-label={`Loading ${title}`}
            className="size-5 animate-pulse rounded bg-slate-100"
            role="status"
          />
        ) : failed ? (
          <CircleAlert aria-hidden="true" className="text-red-500" size={17} />
        ) : null}
      </div>
      {loading ? (
        <div
          aria-hidden="true"
          className="mt-4 h-8 w-16 animate-pulse rounded bg-slate-100"
        />
      ) : (
        <p className="mt-3 text-3xl font-semibold tracking-tight text-slate-900">
          {permitted && !failed ? value ?? "—" : "—"}
        </p>
      )}
      <p className="mt-2 text-xs text-slate-500">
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

function ActivitySkeleton() {
  return (
    <div
      aria-label="Loading recent activity"
      className="animate-pulse space-y-4 rounded-panel border border-slate-200 bg-white p-5"
      role="status"
    >
      {[0, 1, 2].map((item) => (
        <div className="flex items-center justify-between gap-4" key={item}>
          <div className="h-4 w-40 rounded bg-slate-100" />
          <div className="h-4 w-24 rounded bg-slate-100" />
        </div>
      ))}
    </div>
  );
}

function StatusDistribution({
  counts,
}: {
  counts: { status: ExecutionStatus; count: number }[];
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
              <span className="text-slate-600">
                {executionStatusLabels[status]}
              </span>
              <span className="font-medium tabular-nums text-slate-900">
                {count}
              </span>
            </div>
            <div
              aria-label={`${executionStatusLabels[status]} executions`}
              aria-valuemax={100}
              aria-valuemin={0}
              aria-valuenow={percentage}
              className="h-2 overflow-hidden rounded-full bg-slate-100"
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

const activityColumns: TableColumn<ActivityEntry>[] = [
  {
    key: "activity",
    header: "Activity",
    render: (entry) => (
      <Link
        className="font-medium text-slate-800 hover:text-brand-700"
        to={entry.to}
      >
        {entry.title}
      </Link>
    ),
  },
  {
    key: "status",
    header: "Status",
    render: (entry) => (
      <Badge tone={getStatusTone(entry.status)}>{formatStatus(entry.status)}</Badge>
    ),
  },
  {
    key: "updated",
    header: "Updated",
    render: (entry) => (
      <time className="whitespace-nowrap text-slate-500" dateTime={entry.occurredAt}>
        {formatDate(entry.occurredAt)}
      </time>
    ),
  },
];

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
  const tenantSelectionInvalid = Boolean(requestedTenantId && !selectedMembership);
  const tenantId = selectedMembership?.tenantId;
  const permissions = selectedMembership?.permissions ?? [];
  const canCreateWorkflows = permissions.includes(dashboardPermissions.createWorkflows);
  const canReadWorkflows = permissions.includes(dashboardPermissions.workflows);
  const canReadExecutions = permissions.includes(dashboardPermissions.executions);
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
      return getDashboardExecutions(tenantId);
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

  const activities = useMemo(
    () =>
      createActivityEntries(
        workflowsQuery.data?.recent ?? [],
        executionsQuery.data?.recent ?? [],
        tenantId,
      ),
    [workflowsQuery.data?.recent, executionsQuery.data?.recent, tenantId],
  );

  if (activeMemberships.length === 0) {
    return (
      <EmptyState
        description="Your account does not currently have an active workspace membership."
        title="No active workspace"
      />
    );
  }

  if (tenantSelectionInvalid) {
    return (
      <EmptyState
        description="This workspace is not available to your account. Choose an active workspace to continue."
        title="Workspace unavailable"
      />
    );
  }

  const runningCount = executionsQuery.data?.statusCounts.find(
    (item) => item.status === "RUNNING",
  )?.count;
  const failedCount = executionsQuery.data?.statusCounts.find(
    (item) => item.status === "FAILED",
  )?.count;
  const activityIsLoading =
    (canReadWorkflows && workflowsQuery.isLoading) ||
    (canReadExecutions && executionsQuery.isLoading);
  const activityHasError =
    (canReadWorkflows && workflowsQuery.isError) ||
    (canReadExecutions && executionsQuery.isError);

  return (
    <section className="space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <p className="text-sm text-slate-500">
            Live workflow and execution data for your workspace.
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
          <div className="rounded-control border border-slate-200 bg-white px-4 py-2.5">
            <p className="text-[11px] font-medium uppercase tracking-wide text-slate-500">
              Workspace
            </p>
            <p className="mt-0.5 text-sm font-medium text-slate-900">
              {selectedMembership?.tenantName}
            </p>
          </div>
        )}
      </header>

      <div
        className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-5"
        data-testid="dashboard-overview-grid"
      >
        <MetricCard
          description="Across all workflow statuses"
          failed={workflowsQuery.isError}
          loading={canReadWorkflows && workflowsQuery.isLoading}
          permitted={canReadWorkflows}
          title="Total workflows"
          value={workflowsQuery.data?.total}
        />
        <MetricCard
          description="Published workflow definitions"
          failed={workflowsQuery.isError}
          loading={canReadWorkflows && workflowsQuery.isLoading}
          permitted={canReadWorkflows}
          title="Active workflows"
          value={workflowsQuery.data?.published}
        />
        <MetricCard
          description="Currently running workflow instances"
          failed={executionsQuery.isError}
          loading={canReadExecutions && executionsQuery.isLoading}
          permitted={canReadExecutions}
          title="Running executions"
          value={runningCount}
        />
        <MetricCard
          description="Tasks in your pending approval inbox"
          failed={approvalsQuery.isError}
          loading={canReadApprovals && approvalsQuery.isLoading}
          permitted={canReadApprovals}
          title="Pending approvals"
          value={approvalsQuery.data}
        />
        <MetricCard
          description="Workflow instances with failed status"
          failed={executionsQuery.isError}
          loading={canReadExecutions && executionsQuery.isLoading}
          permitted={canReadExecutions}
          title="Failed executions"
          value={failedCount}
        />
      </div>

      <div className="grid grid-cols-1 gap-6 xl:grid-cols-5">
        <section
          aria-labelledby="recent-activity-title"
          className="space-y-4 xl:col-span-3"
        >
          <div>
            <h2
              className="text-base font-semibold text-slate-900"
              id="recent-activity-title"
            >
              Recent activity
            </h2>
            <p className="mt-1 text-sm text-slate-500">
              Recently updated workflows and created workflow runs.
            </p>
          </div>
          {canReadWorkflows && workflowsQuery.isError && (
            <DashboardQueryError
              error={workflowsQuery.error}
              onRetry={() => void workflowsQuery.refetch()}
              title="Workflow activity unavailable"
            />
          )}
          {canReadExecutions && executionsQuery.isError && (
            <DashboardQueryError
              error={executionsQuery.error}
              onRetry={() => void executionsQuery.refetch()}
              title="Execution activity unavailable"
            />
          )}
          {!canReadWorkflows && (
            <PanelPermissionNotice permission={dashboardPermissions.workflows} />
          )}
          {!canReadExecutions && (
            <PanelPermissionNotice permission={dashboardPermissions.executions} />
          )}
          {activityIsLoading && activities.length === 0 ? (
            <ActivitySkeleton />
          ) : activities.length > 0 ? (
            <Table
              columns={activityColumns}
              emptyDescription="Activity will appear here when available."
              emptyTitle="No recent activity"
              rowKey={(entry) => entry.id}
              rows={activities}
            />
          ) : activityHasError || (!canReadWorkflows && !canReadExecutions) ? null : (
            <div className="rounded-panel border border-slate-200 bg-white">
              <EmptyState
                description="Workflow and execution updates will appear here when available."
                title="No recent activity"
              />
            </div>
          )}
        </section>

        <section
          aria-labelledby="execution-overview-title"
          className="space-y-4 xl:col-span-2"
        >
          <div>
            <h2
              className="text-base font-semibold text-slate-900"
              id="execution-overview-title"
            >
              Execution overview
            </h2>
            <p className="mt-1 text-sm text-slate-500">
              Distribution across all workflow instance statuses.
            </p>
          </div>
          {!canReadExecutions ? (
            <PanelPermissionNotice permission={dashboardPermissions.executions} />
          ) : executionsQuery.isLoading ? (
            <div
              aria-label="Loading execution overview"
              className="h-64 animate-pulse rounded-panel border border-slate-200 bg-white"
              role="status"
            />
          ) : executionsQuery.isError ? (
            <DashboardQueryError
              error={executionsQuery.error}
              onRetry={() => void executionsQuery.refetch()}
              title="Execution overview unavailable"
            />
          ) : (
            <div className="rounded-panel border border-slate-200 bg-white p-5 shadow-card">
              <StatusDistribution
                counts={executionsQuery.data?.statusCounts ?? []}
              />
            </div>
          )}
        </section>
      </div>

      {approvalsQuery.isError && canReadApprovals && (
        <DashboardQueryError
          error={approvalsQuery.error}
          onRetry={() => void approvalsQuery.refetch()}
          title="Approval count unavailable"
        />
      )}

      <section
        aria-labelledby="quick-actions-title"
        className="rounded-panel border border-slate-200 bg-white p-5 shadow-card sm:p-6"
      >
        <div className="mb-4">
          <h2
            className="text-base font-semibold text-slate-900"
            id="quick-actions-title"
          >
            Quick actions
          </h2>
          <p className="mt-1 text-sm text-slate-500">
            Jump to a workspace area.
          </p>
        </div>
        <div className="flex flex-wrap gap-3">
          {canCreateWorkflows && <Link
            className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control bg-brand-600 px-4 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
            to={`/workflows?tenantId=${encodeURIComponent(tenantId ?? "")}`}
          >
            <Plus aria-hidden="true" size={16} />
            Create workflow
          </Link>}
          {canReadWorkflows && <Link
            className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control border border-slate-300 bg-white px-4 text-sm font-medium text-slate-700 shadow-sm transition-colors hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
            to={`/workflows?tenantId=${encodeURIComponent(tenantId ?? "")}`}
          >
            <Workflow aria-hidden="true" size={16} />
            View workflows
          </Link>}
          {canReadExecutions && <Link
            className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control border border-slate-300 bg-white px-4 text-sm font-medium text-slate-700 shadow-sm transition-colors hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
            to={`/executions?tenantId=${encodeURIComponent(tenantId ?? "")}`}
          >
            <Activity aria-hidden="true" size={16} />
            View executions
          </Link>}
          {canReadApprovals && <Link
            className="inline-flex min-h-10 items-center justify-center gap-2 rounded-control border border-slate-300 bg-white px-4 text-sm font-medium text-slate-700 shadow-sm transition-colors hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
            to={`/approvals?tenantId=${encodeURIComponent(tenantId ?? "")}`}
          >
            <BadgeCheck aria-hidden="true" size={16} />
            Open approvals
          </Link>}
        </div>
      </section>
    </section>
  );
}
