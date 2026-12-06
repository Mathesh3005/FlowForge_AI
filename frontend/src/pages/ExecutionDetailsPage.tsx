import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import {
  Badge,
  Button,
  Dialog,
  EmptyState,
  ErrorState,
  LoadingState,
} from "../components/ui";
import {
  cancelWorkflowInstance,
  executionQueryKeys,
  getWorkflowInstance,
  type WorkflowInstanceDetail,
} from "../lib/execution-api";
import type { ExecutionStatus } from "../lib/dashboard-api";
import { getApiErrorResponse } from "../lib/api-errors";
import { getExecutionErrorMessage } from "../lib/execution-errors";

const permissions = {
  read: "WORKFLOW_RUN_READ",
  cancel: "WORKFLOW_RUN_CANCEL",
  workflowRead: "WORKFLOW_READ",
} as const;

const cancellableStatuses: ExecutionStatus[] = [
  "PENDING",
  "RUNNING",
  "WAITING_FOR_APPROVAL",
];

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

function formatDate(value: string | null) {
  if (!value) return "Not recorded";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "Time unavailable";
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
}

function formatDuration(startedAt: string | null, completedAt: string | null) {
  if (!startedAt || !completedAt) return "Not available";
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

function workflowHref(workflowId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/workflows/${encodeURIComponent(workflowId)}?${query.toString()}`;
}

function DataPanel({
  title,
  value,
  emptyDescription,
}: {
  title: string;
  value: Record<string, unknown> | null;
  emptyDescription: string;
}) {
  const isEmpty = value === null || Object.keys(value).length === 0;
  return (
    <section
      aria-label={title}
      className="min-w-0 rounded-panel border border-slate-200 bg-white p-5 shadow-card"
    >
      <h2 className="text-sm font-semibold text-slate-900">{title}</h2>
      {isEmpty ? (
        <p className="mt-3 text-sm text-slate-500">{emptyDescription}</p>
      ) : (
        <pre className="mt-3 max-h-96 overflow-auto rounded-control bg-slate-50 p-4 text-xs leading-5 text-slate-700">
          {JSON.stringify(value, null, 2)}
        </pre>
      )}
    </section>
  );
}

function LifecyclePanel({ instance }: { instance: WorkflowInstanceDetail }) {
  const events = [
    { label: "Created", value: instance.createdAt },
    { label: "Started", value: instance.startedAt },
    { label: "Completed", value: instance.completedAt },
  ];
  return (
    <section className="rounded-panel border border-slate-200 bg-white p-5 shadow-card">
      <h2 className="text-sm font-semibold text-slate-900">Lifecycle timestamps</h2>
      <p className="mt-1 text-xs text-slate-500">
        These are the lifecycle timestamps exposed by the instance API, not a status-transition event stream.
      </p>
      <ol className="mt-5 space-y-4">
        {events.map((event) => (
          <li className="flex items-start gap-3" key={event.label}>
            <span
              aria-hidden="true"
              className={`mt-1.5 size-2 shrink-0 rounded-full ${
                event.value ? "bg-brand-600" : "bg-slate-300"
              }`}
            />
            <div className="flex min-w-0 flex-1 items-baseline justify-between gap-3">
              <span className="text-sm font-medium text-slate-800">{event.label}</span>
              {event.value ? (
                <time
                  className="text-right text-sm text-slate-500"
                  dateTime={event.value}
                >
                  {formatDate(event.value)}
                </time>
              ) : (
                <span className="text-right text-sm text-slate-400">
                  Not recorded
                </span>
              )}
            </div>
          </li>
        ))}
      </ol>
    </section>
  );
}

function DetailMetadata({
  label,
  value,
}: {
  label: string;
  value: string;
}) {
  return (
    <div className="min-w-0">
      <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
        {label}
      </dt>
      <dd className="mt-1 break-all text-sm text-slate-800">{value}</dd>
    </div>
  );
}

export function ExecutionDetailsPage() {
  const { instanceId } = useParams();
  const [searchParams] = useSearchParams();
  const { currentUser } = useAuth();
  const queryClient = useQueryClient();
  const [cancelDialogOpen, setCancelDialogOpen] = useState(false);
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
  const selectedPermissions = selectedMembership?.permissions ?? [];
  const canRead = selectedPermissions.includes(permissions.read);
  const canCancel = selectedPermissions.includes(permissions.cancel);
  const canReadWorkflow = selectedPermissions.includes(permissions.workflowRead);

  const detailQuery = useQuery({
    queryKey:
      tenantId && instanceId
        ? executionQueryKeys.detail(tenantId, instanceId)
        : ["executions", "unavailable", "detail"],
    queryFn: () => {
      if (!tenantId || !instanceId) {
        throw new Error("An active workspace and execution are required.");
      }
      return getWorkflowInstance(tenantId, instanceId);
    },
    enabled: Boolean(
      tenantId &&
        instanceId &&
        canRead &&
        activeMemberships.length > 0 &&
        !tenantSelectionInvalid,
    ),
    retry: false,
  });

  const cancelMutation = useMutation({
    mutationFn: ({
      targetTenantId,
      targetInstanceId,
    }: {
      targetTenantId: string;
      targetInstanceId: string;
    }) => cancelWorkflowInstance(targetTenantId, targetInstanceId),
    onSuccess: async (updated, variables) => {
      queryClient.setQueryData(
        executionQueryKeys.detail(
          variables.targetTenantId,
          variables.targetInstanceId,
        ),
        updated,
      );
      await queryClient.invalidateQueries({
        queryKey: executionQueryKeys.tenant(variables.targetTenantId),
      });
      setCancelDialogOpen(false);
    },
  });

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

  if (detailQuery.isPending) {
    return <LoadingState label="Loading execution details…" />;
  }

  if (detailQuery.isError) {
    const response = getApiErrorResponse(detailQuery.error);
    return (
      <div className="space-y-4">
        <Link
          className="text-sm font-medium text-brand-700 hover:text-brand-800"
          to={tenantId ? `/executions?${new URLSearchParams({ tenantId })}` : "/executions"}
        >
          Back to executions
        </Link>
        <ErrorState
          description={getExecutionErrorMessage(
            detailQuery.error,
            "Execution details could not be loaded. Try again.",
          )}
          onRetry={() => void detailQuery.refetch()}
          title={response?.status === 403 ? "Access denied" : "Execution unavailable"}
        />
      </div>
    );
  }

  const instance = detailQuery.data;
  const isCancellable = cancellableStatuses.includes(instance.status);
  const listHref = tenantId
    ? `/executions?${new URLSearchParams({ tenantId })}`
    : "/executions";
  const mutationError = cancelMutation.isError
    ? getExecutionErrorMessage(
        cancelMutation.error,
        "The execution could not be cancelled. Try again.",
      )
    : "";

  return (
    <section className="space-y-6">
      <header className="space-y-4">
        <Link
          className="text-sm font-medium text-brand-700 hover:text-brand-800"
          to={listHref}
        >
          Back to executions
        </Link>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-3">
              <h1 className="text-2xl font-semibold tracking-tight text-slate-900">
                Execution details
              </h1>
              <Badge tone={statusTone(instance.status)}>
                {statusLabels[instance.status]}
              </Badge>
            </div>
            <p className="mt-2 break-all font-mono text-sm text-slate-500">
              {instance.id}
            </p>
          </div>
          {canCancel && isCancellable ? (
            <Button
              onClick={() => {
                cancelMutation.reset();
                setCancelDialogOpen(true);
              }}
              variant="danger"
            >
              Cancel execution
            </Button>
          ) : null}
        </div>
        {isCancellable && !canCancel ? (
          <p className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
            This run is active, but your membership does not include WORKFLOW_RUN_CANCEL access.
          </p>
        ) : null}
      </header>

      <section
        aria-labelledby="execution-information-heading"
        className="rounded-panel border border-slate-200 bg-white p-5 shadow-card"
      >
        <h2
          className="text-base font-semibold text-slate-900"
          id="execution-information-heading"
        >
          Execution information
        </h2>
        <dl className="mt-5 grid grid-cols-1 gap-x-8 gap-y-5 sm:grid-cols-2 xl:grid-cols-3">
          <div className="min-w-0">
            <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
              Workflow
            </dt>
            <dd className="mt-1 break-all text-sm">
              {canReadWorkflow && tenantId ? (
                <Link
                  className="font-mono text-brand-700 hover:text-brand-800"
                  to={workflowHref(instance.workflowId, tenantId)}
                >
                  {instance.workflowId}
                </Link>
              ) : (
                <span className="font-mono text-slate-800">
                  {instance.workflowId}
                </span>
              )}
            </dd>
          </div>
          <DetailMetadata
            label="Pinned workflow version ID"
            value={instance.workflowVersionId}
          />
          <DetailMetadata
            label="Requested by membership ID"
            value={instance.requestedByMembershipId}
          />
          <DetailMetadata label="Correlation ID" value={instance.correlationId} />
          <DetailMetadata
            label="Execution duration"
            value={formatDuration(instance.startedAt, instance.completedAt)}
          />
          <DetailMetadata
            label="Last updated"
            value={formatDate(instance.updatedAt)}
          />
        </dl>
      </section>

      <div className="grid grid-cols-1 gap-4 xl:grid-cols-2">
        <LifecyclePanel instance={instance} />
        <section className="rounded-panel border border-amber-200 bg-amber-50 p-5">
          <h2 className="text-sm font-semibold text-amber-950">
            Step and attempt history unavailable
          </h2>
          <p className="mt-2 text-sm leading-6 text-amber-900">
            The backend persists step executions and attempts but does not expose
            read endpoints for their status, duration, retry history, or failure
            details. This page does not infer or fabricate those records.
          </p>
          {instance.status === "FAILED" ? (
            <p className="mt-3 text-sm font-medium text-amber-950">
              Failure details are not included in the workflow-instance response.
            </p>
          ) : null}
        </section>
      </div>

      <div className="grid grid-cols-1 gap-4 xl:grid-cols-3">
        <DataPanel
          emptyDescription="No input data was recorded for this execution."
          title="Input data"
          value={instance.inputData}
        />
        <DataPanel
          emptyDescription="No context data was recorded for this execution."
          title="Context data"
          value={instance.contextData}
        />
        <DataPanel
          emptyDescription="No output data is available for this execution."
          title="Output data"
          value={instance.outputData}
        />
      </div>

      <Dialog
        description="This cancels the active workflow instance and cannot be undone."
        onClose={() => setCancelDialogOpen(false)}
        open={cancelDialogOpen}
        title="Cancel workflow execution?"
      >
        <div className="space-y-4">
          <p className="text-sm leading-6 text-slate-600">
            The backend will verify the current execution state before cancelling it.
          </p>
          {mutationError ? (
            <p className="text-sm text-red-700" role="alert">
              {mutationError}
            </p>
          ) : null}
          <div className="flex flex-wrap justify-end gap-2">
            <Button
              disabled={cancelMutation.isPending}
              onClick={() => setCancelDialogOpen(false)}
              variant="secondary"
            >
              Keep execution
            </Button>
            <Button
              disabled={cancelMutation.isPending}
              onClick={() => {
                if (tenantId && instanceId && canCancel && isCancellable) {
                  cancelMutation.mutate({
                    targetTenantId: tenantId,
                    targetInstanceId: instanceId,
                  });
                }
              }}
              variant="danger"
            >
              {cancelMutation.isPending ? "Cancelling…" : "Confirm cancellation"}
            </Button>
          </div>
        </div>
      </Dialog>
    </section>
  );
}
