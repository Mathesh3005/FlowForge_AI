import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  Select,
  Table,
  type TableColumn,
} from "../components/ui";
import {
  approvalQueryKeys,
  listPendingApprovals,
} from "../lib/approval-api";
import type {
  ApprovalTaskStatus,
  ApprovalTaskSummary,
} from "../lib/dashboard-api";
import { getApiErrorResponse } from "../lib/api-errors";
import { getApprovalErrorMessage } from "../lib/approval-errors";

const pageSize = 20;
const permissions = {
  read: "APPROVAL_TASK_READ",
  workflowRead: "WORKFLOW_READ",
  executionRead: "WORKFLOW_RUN_READ",
} as const;

const statusLabels: Record<ApprovalTaskStatus, string> = {
  PENDING: "Pending",
  APPROVED: "Approved",
  REJECTED: "Rejected",
  CANCELLED: "Cancelled",
  EXPIRED: "Expired",
};

function statusTone(
  status: ApprovalTaskStatus,
): "neutral" | "green" | "amber" | "red" {
  if (status === "APPROVED") return "green";
  if (status === "PENDING") return "amber";
  if (status === "REJECTED" || status === "EXPIRED") return "red";
  return "neutral";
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

function isPastDue(task: ApprovalTaskSummary) {
  if (task.status !== "PENDING" || !task.dueAt) return false;
  const dueAt = new Date(task.dueAt).getTime();
  return Number.isFinite(dueAt) && dueAt < Date.now();
}

function approvalHref(taskId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/approvals/${encodeURIComponent(taskId)}?${query.toString()}`;
}

function workflowHref(workflowId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/workflows/${encodeURIComponent(workflowId)}?${query.toString()}`;
}

function executionHref(instanceId: string, tenantId: string) {
  const query = new URLSearchParams({ tenantId });
  return `/executions/${encodeURIComponent(instanceId)}?${query.toString()}`;
}

function assignmentLabel(
  task: ApprovalTaskSummary,
  currentMembershipId: string,
) {
  const assignees: string[] = [];
  if (task.assignedToMembershipId) {
    assignees.push(
      task.assignedToMembershipId === currentMembershipId
        ? "You"
        : `Membership ${task.assignedToMembershipId}`,
    );
  }
  if (task.assignedRoleCode) {
    assignees.push(`Role ${task.assignedRoleCode}`);
  }
  return assignees.length > 0 ? assignees.join(" · ") : "Unassigned";
}

function ApprovalInboxSkeleton() {
  return (
    <section aria-label="Loading your approval inbox" className="space-y-6">
      <div className="h-20 animate-pulse rounded-panel border border-border-subtle bg-surface" />
      <div className="h-32 animate-pulse rounded-panel border border-border-subtle bg-surface" />
      <div
        aria-label="Loading your approval inbox"
        className="space-y-3 rounded-panel border border-border-subtle bg-surface p-5"
        role="status"
      >
        <span className="sr-only">Loading your approval inbox…</span>
        {Array.from({ length: 5 }, (_, index) => (
          <div
            aria-hidden="true"
            className="h-12 animate-pulse rounded-control bg-surface-raised"
            key={index}
          />
        ))}
      </div>
    </section>
  );
}

export function ApprovalsPage() {
  const { currentUser } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const [page, setPage] = useState(0);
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
  const permissionsForTenant = selectedMembership?.permissions ?? [];
  const canRead = permissionsForTenant.includes(permissions.read);
  const canReadWorkflows = permissionsForTenant.includes(
    permissions.workflowRead,
  );
  const canReadExecutions = permissionsForTenant.includes(
    permissions.executionRead,
  );

  const inboxQuery = useQuery({
    queryKey: tenantId
      ? approvalQueryKeys.inbox(tenantId, page, pageSize)
      : ["approvals", "unavailable", "inbox"],
    queryFn: () => {
      if (!tenantId) throw new Error("An active workspace is required.");
      return listPendingApprovals(tenantId, page, pageSize);
    },
    enabled: Boolean(
      tenantId &&
        canRead &&
        activeMemberships.length > 0 &&
        !tenantSelectionInvalid,
    ),
    retry: false,
  });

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
        description="Select a workspace where you have an active membership to view approvals."
        title="Workspace unavailable"
      />
    );
  }

  if (!canRead) {
    return (
      <ErrorState
        description="Your current workspace membership does not include APPROVAL_TASK_READ access."
        title="Access denied"
      />
    );
  }

  if (inboxQuery.isPending) {
    return <ApprovalInboxSkeleton />;
  }

  if (inboxQuery.isError) {
    const response = getApiErrorResponse(inboxQuery.error);
    return (
      <ErrorState
        description={getApprovalErrorMessage(
          inboxQuery.error,
          "The approval inbox could not be loaded. Try again.",
        )}
        onRetry={() => void inboxQuery.refetch()}
        title={response?.status === 403 ? "Access denied" : "Approval inbox unavailable"}
      />
    );
  }

  const tasks = inboxQuery.data.content;
  const totalElements = inboxQuery.data.totalElements;
  const totalPages = inboxQuery.data.totalPages;
  const firstRecord = totalElements === 0 ? 0 : page * pageSize + 1;
  const lastRecord = Math.min((page + 1) * pageSize, totalElements);
  const membershipId = selectedMembership.membershipId;

  const columns: TableColumn<ApprovalTaskSummary>[] = [
    {
      key: "task",
      header: "Approval task",
      render: (task) => (
        <div className="min-w-36">
          <Link
            className="font-medium text-slate-900 hover:text-brand-700"
            to={tenantId ? approvalHref(task.id, tenantId) : "/approvals"}
            title={task.id}
          >
            Approval {task.id.slice(0, 8)}
          </Link>
          <p className="mt-1 font-mono text-xs text-slate-500">{task.id}</p>
        </div>
      ),
    },
    {
      key: "workflow",
      header: "Workflow ID",
      render: (task) => (
        <div className="min-w-44">
          {canReadWorkflows && tenantId ? (
            <Link
              className="break-all font-mono text-xs text-brand-700 hover:text-accent-primary"
              to={workflowHref(task.workflowDefinitionId, tenantId)}
              title={task.workflowDefinitionId}
            >
              {task.workflowDefinitionId}
            </Link>
          ) : (
            <span className="break-all font-mono text-xs text-slate-700">
              {task.workflowDefinitionId}
            </span>
          )}
        </div>
      ),
    },
    {
      key: "execution",
      header: "Execution",
      render: (task) => (
        <div className="min-w-44">
          {canReadExecutions && tenantId ? (
            <Link
              className="break-all font-mono text-xs text-brand-700 hover:text-accent-primary"
              to={executionHref(task.workflowInstanceId, tenantId)}
              title={task.workflowInstanceId}
            >
              {task.workflowInstanceId}
            </Link>
          ) : (
            <span className="break-all font-mono text-xs text-slate-700">
              {task.workflowInstanceId}
            </span>
          )}
        </div>
      ),
    },
    {
      key: "step",
      header: "Step execution",
      render: (task) => (
        <span className="min-w-40 break-all font-mono text-xs text-text-secondary">
          {task.stepExecutionId}
        </span>
      ),
    },
    {
      key: "requester",
      header: "Requested by",
      render: (task) => (
        <span className="min-w-40 break-all font-mono text-xs text-text-secondary">
          {task.requestedByMembershipId}
        </span>
      ),
    },
    {
      key: "assignee",
      header: "Assigned to",
      render: (task) => (
        <span className="text-sm text-slate-700">
          {assignmentLabel(task, membershipId)}
        </span>
      ),
    },
    {
      key: "status",
      header: "Status",
      render: (task) => (
        <div className="flex flex-wrap items-center gap-2">
          <Badge tone={statusTone(task.status)}>{statusLabels[task.status]}</Badge>
          {isPastDue(task) ? <Badge tone="red">Past due</Badge> : null}
        </div>
      ),
    },
    {
      key: "due",
      header: "Due",
      render: (task) => (
        <time
          className="whitespace-nowrap text-slate-600"
          dateTime={task.dueAt ?? undefined}
        >
          {formatDate(task.dueAt)}
        </time>
      ),
    },
    {
      key: "created",
      header: "Created",
      render: (task) => (
        <time className="whitespace-nowrap text-slate-600" dateTime={task.createdAt}>
          {formatDate(task.createdAt)}
        </time>
      ),
    },
  ];

  return (
    <section className="space-y-6">
      <header className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-text-primary">
            Approval inbox
          </h1>
          <p className="mt-1 text-sm text-text-secondary">
            Review pending tasks assigned to your membership or tenant roles.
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
            <p className="mt-0.5 text-sm font-medium text-text-primary">
              {selectedMembership.tenantName}
            </p>
          </div>
        )}
      </header>

      <article
        aria-labelledby="pending-approvals-heading"
        className="rounded-panel border border-border-subtle bg-surface-raised p-5 shadow-card sm:p-6"
      >
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <h2
              className="text-sm font-medium text-text-secondary"
              id="pending-approvals-heading"
            >
              Pending approvals
            </h2>
            <p
              aria-live="polite"
              className="mt-3 text-3xl font-semibold tracking-tight text-text-primary"
            >
              {totalElements.toLocaleString()}
            </p>
          </div>
          <p className="max-w-md text-sm leading-6 text-text-secondary">
            Total pending tasks assigned directly to you or to one of your
            workspace roles. The backend inbox does not support status filters.
          </p>
        </div>
      </article>

      <section aria-labelledby="approval-list-heading" className="space-y-4">
        <div>
          <h2
            className="text-base font-semibold text-text-primary"
            id="approval-list-heading"
          >
            Pending tasks
          </h2>
          <p className="mt-1 text-sm text-text-secondary">
            Oldest tasks appear first, as returned by the backend.
          </p>
        </div>
        <Table
          columns={columns}
          emptyDescription="New approval tasks assigned to you or your tenant roles will appear here."
          emptyTitle="No pending approvals"
          rowKey={(task) => task.id}
          rows={tasks}
        />
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <p aria-live="polite" className="text-sm text-text-secondary">
            {firstRecord}–{lastRecord} of {totalElements.toLocaleString()} tasks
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
      </section>
    </section>
  );
}
