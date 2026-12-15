import { useQuery } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  Input,
  Select,
  Table,
  type TableColumn,
} from "../components/ui";
import {
  executionQueryKeys,
  getExecutionStatusCounts,
  listWorkflowInstances,
  type ExecutionListParams,
} from "../lib/execution-api";
import {
  executionStatuses,
  type ExecutionStatus,
  type ExecutionStatusCount,
  type WorkflowInstanceSummary,
} from "../lib/dashboard-api";
import { getApiErrorResponse } from "../lib/api-errors";
import { getExecutionErrorMessage } from "../lib/execution-errors";

const permissions = {
  read: "WORKFLOW_RUN_READ",
  workflowRead: "WORKFLOW_READ",
} as const;

const pageSize = 20;
const workflowIdPattern =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const statusLabels: Record<ExecutionStatus, string> = {
  PENDING: "Pending",
  RUNNING: "Running",
  WAITING_FOR_APPROVAL: "Waiting for approval",
  COMPLETED: "Completed",
  FAILED: "Failed",
  CANCELLED: "Cancelled",
};

function statusTone(
  status: ExecutionStatus,
): "neutral" | "blue" | "green" | "amber" | "red" {
  if (status === "FAILED") return "red";
  if (status === "COMPLETED") return "green";
  if (status === "RUNNING") return "blue";
  if (status === "PENDING" || status === "WAITING_FOR_APPROVAL") return "amber";
  return "neutral";
}

function parseStatus(value: string): ExecutionStatus | "" {
  return executionStatuses.find((status) => status === value) ?? "";
}

function formatDate(value: string | null) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "Time unavailable";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
}

function formatDuration(
  startedAt: string | null,
  completedAt: string | null,
  status: ExecutionStatus,
) {
  if (!startedAt) return "Not recorded";
  if (!completedAt) {
    return ["PENDING", "RUNNING", "WAITING_FOR_APPROVAL"].includes(status)
      ? "In progress"
      : "Not available";
  }

  const start = new Date(startedAt).getTime();
  const end = new Date(completedAt).getTime();
  if (!Number.isFinite(start) || !Number.isFinite(end) || end < start) {
    return "Not available";
  }

  const totalSeconds = Math.floor((end - start) / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  if (hours > 0) return `${hours}h ${minutes}m`;
  if (minutes > 0) return `${minutes}m ${seconds}s`;
  return `${seconds}s`;
}

function executionHref(instanceId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/executions/${encodeURIComponent(instanceId)}?${query.toString()}`;
}

function workflowHref(workflowId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/workflows/${encodeURIComponent(workflowId)}?${query.toString()}`;
}

function MetricCard({
  status,
  count,
}: {
  status: ExecutionStatus;
  count: number;
}) {
  return (
    <article className="rounded-panel border border-border-subtle bg-surface-raised p-4 shadow-card transition-colors hover:bg-surface-hover sm:p-5">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-sm font-medium text-text-secondary">{statusLabels[status]}</h2>
        <Badge aria-label={`${statusLabels[status]} execution status`} tone={statusTone(status)}>
          {status}
        </Badge>
      </div>
      <p className="mt-4 text-3xl font-semibold tracking-tight text-text-primary">
        {count.toLocaleString()}
      </p>
      <p className="mt-1 text-xs text-text-muted">Executions in this workspace</p>
    </article>
  );
}

function StatusSummary({
  counts,
}: {
  counts: ExecutionStatusCount[];
}) {
  const countByStatus = new Map(
    counts.map(({ status, count }) => [status, count]),
  );
  return (
    <div
      className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3"
      data-testid="execution-status-grid"
    >
      {executionStatuses.map((status) => (
        <MetricCard
          count={countByStatus.get(status) ?? 0}
          key={status}
          status={status}
        />
      ))}
    </div>
  );
}

function LoadingCards() {
  return (
    <div
      aria-label="Loading execution status summary"
      className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3"
      role="status"
    >
      {executionStatuses.map((status) => (
        <div
          aria-hidden="true"
          className="h-28 animate-pulse rounded-panel border border-border-subtle bg-surface"
          key={status}
        />
      ))}
    </div>
  );
}

export function ExecutionsPage() {
  const { currentUser } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const activeMemberships = (currentUser?.memberships ?? []).filter(
    (membership) => membership.status === "ACTIVE",
  );
  const requestedTenantId = searchParams.get("tenantId");
  const selectedMembership =
    requestedTenantId === null
      ? activeMemberships[0]
      : activeMemberships.find(
          (membership) => membership.tenantId === requestedTenantId,
        );
  const tenantSelectionInvalid =
    requestedTenantId !== null && !selectedMembership;
  const tenantId = selectedMembership?.tenantId;
  const tenantName = selectedMembership?.tenantName;
  const selectedPermissions = selectedMembership?.permissions ?? [];
  const canRead = selectedPermissions.includes(permissions.read);
  const canReadWorkflows = selectedPermissions.includes(permissions.workflowRead);

  const [status, setStatus] = useState<ExecutionStatus | "">("");
  const [workflowInput, setWorkflowInput] = useState("");
  const [appliedWorkflowId, setAppliedWorkflowId] = useState("");
  const [filterError, setFilterError] = useState("");
  const [page, setPage] = useState(0);

  const listParams: ExecutionListParams = {
    page,
    size: pageSize,
    ...(status ? { status } : {}),
    ...(appliedWorkflowId ? { workflowId: appliedWorkflowId } : {}),
  };
  const listQuery = useQuery({
    queryKey: tenantId
      ? executionQueryKeys.list(tenantId, listParams)
      : ["executions", "unavailable", "list"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return listWorkflowInstances(tenantId, listParams);
    },
    enabled: Boolean(tenantId && canRead && !tenantSelectionInvalid),
    retry: false,
  });
  const countsQuery = useQuery({
    queryKey: tenantId
      ? executionQueryKeys.counts(tenantId)
      : ["executions", "unavailable", "counts"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return getExecutionStatusCounts(tenantId);
    },
    enabled: Boolean(tenantId && canRead && !tenantSelectionInvalid),
    retry: false,
  });

  function handleFilterSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const candidate = workflowInput.trim();
    if (candidate && !workflowIdPattern.test(candidate)) {
      setFilterError("Enter a valid workflow ID.");
      return;
    }
    setFilterError("");
    setAppliedWorkflowId(candidate);
    setPage(0);
  }

  function handleClearFilters() {
    setStatus("");
    setWorkflowInput("");
    setAppliedWorkflowId("");
    setFilterError("");
    setPage(0);
  }

  function handleTenantChange(nextTenantId: string) {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.set("tenantId", nextTenantId);
    setSearchParams(nextParams, { replace: true });
    setPage(0);
  }

  if (activeMemberships.length === 0) {
    return (
      <EmptyState
        description="Your account does not currently have an active workspace membership."
        title="No active workspace"
      />
    );
  }

  if (tenantSelectionInvalid || !selectedMembership) {
    return (
      <ErrorState
        description="Select a workspace where you have an active membership to view execution data."
        title="Workspace unavailable"
      />
    );
  }

  if (!canRead) {
    return (
      <ErrorState
        description="Your current workspace membership does not include WORKFLOW_RUN_READ access."
        title="Access denied"
      />
    );
  }

  const columns: TableColumn<WorkflowInstanceSummary>[] = [
    {
      key: "execution",
      header: "Execution",
      render: (instance) => (
        <div className="min-w-36">
          <Link
            className="font-medium text-slate-900 hover:text-brand-700"
            to={tenantId ? executionHref(instance.id, tenantId) : "/executions"}
            title={instance.id}
          >
            Run {instance.id.slice(0, 8)}
          </Link>
          <p className="mt-1 font-mono text-xs text-slate-500">{instance.id}</p>
        </div>
      ),
    },
    {
      key: "workflow",
      header: "Workflow ID",
      render: (instance) => (
        <div className="min-w-48">
          {canReadWorkflows && tenantId ? (
            <Link
              className="break-all font-mono text-xs text-brand-700 hover:text-accent-primary"
              to={workflowHref(instance.workflowId, tenantId)}
              title={instance.workflowId}
            >
              {instance.workflowId}
            </Link>
          ) : (
            <span className="break-all font-mono text-xs text-slate-700">
              {instance.workflowId}
            </span>
          )}
        </div>
      ),
    },
    {
      key: "status",
      header: "Status",
      render: (instance) => (
        <Badge tone={statusTone(instance.status)}>
          {statusLabels[instance.status]}
        </Badge>
      ),
    },
    {
      key: "started",
      header: "Started",
      render: (instance) => (
        <time className="whitespace-nowrap text-slate-600" dateTime={instance.startedAt ?? undefined}>
          {formatDate(instance.startedAt)}
        </time>
      ),
    },
    {
      key: "duration",
      header: "Duration",
      render: (instance) => (
        <span className="whitespace-nowrap text-text-secondary">
          {formatDuration(instance.startedAt, instance.completedAt, instance.status)}
        </span>
      ),
    },
    {
      key: "created",
      header: "Created",
      render: (instance) => (
        <time className="whitespace-nowrap text-slate-600" dateTime={instance.createdAt}>
          {formatDate(instance.createdAt)}
        </time>
      ),
    },
    {
      key: "completed",
      header: "Completed",
      render: (instance) => (
        <time className="whitespace-nowrap text-slate-600" dateTime={instance.completedAt ?? undefined}>
          {formatDate(instance.completedAt)}
        </time>
      ),
    },
  ];

  const listErrorResponse = getApiErrorResponse(listQuery.error);
  const countsError = countsQuery.error
    ? getExecutionErrorMessage(
        countsQuery.error,
        "Execution status counts could not be loaded.",
      )
    : "";
  const records = listQuery.data?.content ?? [];
  const totalElements = listQuery.data?.totalElements ?? 0;
  const totalPages = listQuery.data?.totalPages ?? 0;
  const firstRecord = totalElements === 0 ? 0 : page * pageSize + 1;
  const lastRecord = Math.min((page + 1) * pageSize, totalElements);

  return (
    <section className="space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-text-primary">
            Execution monitoring
          </h1>
          <p className="mt-1 text-sm text-text-secondary">
            Review workflow runs and their current status.
          </p>
        </div>
        {activeMemberships.length > 1 ? (
          <div className="w-full sm:max-w-xs">
            <Select
              label="Workspace"
              onChange={(event) => handleTenantChange(event.target.value)}
              options={activeMemberships.map((membership) => ({
                label: membership.tenantName,
                value: membership.tenantId,
              }))}
              value={tenantId}
            />
          </div>
        ) : (
          <div className="rounded-control border border-border-subtle bg-surface px-4 py-2.5">
            <p className="text-[11px] font-medium uppercase tracking-wide text-text-muted">
              Workspace
            </p>
            <p className="mt-0.5 text-sm font-medium text-text-primary">{tenantName}</p>
          </div>
        )}
      </header>

      <section aria-labelledby="execution-status-heading" className="space-y-3">
        <div>
          <h2
            className="text-base font-semibold text-text-primary"
            id="execution-status-heading"
          >
            Status overview
          </h2>
          <p className="mt-1 text-sm text-text-secondary">
            Counts reflect all tenant runs, not only the current page.
          </p>
        </div>
        {countsQuery.isPending ? (
          <LoadingCards />
        ) : countsQuery.isError ? (
          <ErrorState
            description={countsError}
            onRetry={() => void countsQuery.refetch()}
            title="Status summary unavailable"
          />
        ) : (
          <StatusSummary counts={countsQuery.data} />
        )}
      </section>

      <section aria-labelledby="execution-history-heading" className="space-y-4">
        <div>
          <h2
            className="text-base font-semibold text-text-primary"
            id="execution-history-heading"
          >
            Search and filter executions
          </h2>
          <p className="mt-1 text-sm text-text-secondary">
            Newest runs appear first. Search by workflow ID and filter using backend-supported statuses.
          </p>
        </div>

        <form
          className="grid grid-cols-1 items-end gap-3 rounded-panel border border-border-subtle bg-surface-raised p-4 sm:grid-cols-2 xl:grid-cols-[minmax(12rem,0.7fr)_minmax(18rem,1.3fr)_auto]"
          onSubmit={handleFilterSubmit}
        >
          <Select
            label="Status"
            onChange={(event) => {
              setStatus(parseStatus(event.target.value));
              setPage(0);
            }}
            options={[
              { label: "All statuses", value: "" },
              ...executionStatuses.map((value) => ({
                label: statusLabels[value],
                value,
              })),
            ]}
            value={status}
          />
          <Input
            error={filterError}
            hint="Exact workflow ID; free-text search is not supported."
            label="Workflow ID"
            onChange={(event) => setWorkflowInput(event.target.value)}
            placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
            value={workflowInput}
          />
          <div className="flex flex-wrap gap-2 sm:col-span-2 xl:col-span-1">
            <Button type="submit" variant="secondary">
              Apply filters
            </Button>
            <Button onClick={handleClearFilters} type="button" variant="ghost">
              Clear
            </Button>
          </div>
        </form>

        {listQuery.isPending ? (
          <div
            aria-label="Loading executions"
            className="min-h-64 animate-pulse rounded-panel border border-border-subtle bg-surface"
            role="status"
          />
        ) : listQuery.isError ? (
          <ErrorState
            description={getExecutionErrorMessage(
              listQuery.error,
              "Execution history could not be loaded. Try again.",
            )}
            onRetry={() => void listQuery.refetch()}
            title={listErrorResponse?.status === 403 ? "Access denied" : "Executions unavailable"}
          />
        ) : (
          <>
            <Table
              columns={columns}
              emptyDescription={
                status || appliedWorkflowId
                  ? "No executions match these filters. Clear the filters to see all available runs."
                  : "Executions will appear here after workflows are run."
              }
              emptyTitle={
                status || appliedWorkflowId
                  ? "No matching executions"
                  : "No executions yet"
              }
              rowKey={(instance) => instance.id}
              rows={records}
            />
            <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
              <p className="text-sm text-text-secondary" aria-live="polite">
                {firstRecord}–{lastRecord} of {totalElements.toLocaleString()} executions
              </p>
              <div className="flex gap-2">
                <Button
                  disabled={page <= 0}
                  onClick={() => setPage((current) => Math.max(0, current - 1))}
                  variant="secondary"
                >
                  Previous
                </Button>
                <span className="flex min-h-10 items-center px-2 text-sm text-text-secondary">
                  Page {totalPages === 0 ? 0 : page + 1} of {totalPages}
                </span>
                <Button
                  disabled={page + 1 >= totalPages}
                  onClick={() => setPage((current) => current + 1)}
                  variant="secondary"
                >
                  Next
                </Button>
              </div>
            </div>
          </>
        )}
      </section>
    </section>
  );
}
