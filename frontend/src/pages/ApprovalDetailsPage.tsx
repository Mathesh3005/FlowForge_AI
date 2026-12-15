import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { useSessionMutation } from "../app/session-mutation";
import {
  Badge,
  Button,
  Dialog,
  EmptyState,
  ErrorState,
} from "../components/ui";
import {
  approvalQueryKeys,
  decideApprovalTask,
  getApprovalDecisions,
  getApprovalTask,
  type ApprovalDecisionAction,
  type ApprovalDecisionSummary,
} from "../lib/approval-api";
import type {
  ApprovalTaskStatus,
  ApprovalTaskSummary,
} from "../lib/dashboard-api";
import { getApiErrorResponse } from "../lib/api-errors";
import {
  getApprovalErrorMessage,
  getApprovalFieldError,
} from "../lib/approval-errors";

const permissions = {
  read: "APPROVAL_TASK_READ",
  decide: "APPROVAL_DECIDE",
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

function MetadataItem({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
        {label}
      </dt>
      <dd className="mt-1 break-all text-sm text-text-primary">{value}</dd>
    </div>
  );
}

function ApprovalDetailsSkeleton() {
  return (
    <section aria-label="Loading approval details" className="space-y-6">
      <div
        aria-label="Loading approval details"
        className="space-y-4"
        role="status"
      >
        <span className="sr-only">Loading approval details…</span>
        <div aria-hidden="true" className="h-6 w-40 animate-pulse rounded bg-surface-raised" />
        <div aria-hidden="true" className="h-20 animate-pulse rounded-panel border border-border-subtle bg-surface" />
      </div>
      <div
        aria-hidden="true"
        className="grid gap-3 rounded-panel border border-border-subtle bg-surface-raised p-5 sm:grid-cols-2 xl:grid-cols-3"
      >
        {Array.from({ length: 6 }, (_, index) => (
          <div className="h-12 animate-pulse rounded-control bg-surface" key={index} />
        ))}
      </div>
      <div aria-hidden="true" className="h-48 animate-pulse rounded-panel border border-border-subtle bg-surface" />
    </section>
  );
}

function DecisionHistory({
  decisions,
}: {
  decisions: ApprovalDecisionSummary[];
}) {
  if (decisions.length === 0) {
    return (
      <EmptyState
        description="Decision records and comments will appear here after a decision is made."
        title="No decisions recorded"
      />
    );
  }

  return (
    <ol className="space-y-4 border-l border-border-subtle pl-6">
      {decisions.map((decision) => (
        <li className="relative space-y-2 rounded-panel border border-border-subtle bg-surface p-4 sm:p-5" key={decision.id}>
          <span
            aria-hidden="true"
            className={`absolute -left-[1.9rem] top-5 size-3 rounded-full ring-4 ring-surface ${
              decision.decision === "APPROVED" ? "bg-green-600" : "bg-red-600"
            }`}
          />
          <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex flex-wrap items-center gap-2">
              <Badge
                aria-label={`Decision: ${decision.decision}`}
                tone={decision.decision === "APPROVED" ? "green" : "red"}
              >
                {decision.decision === "APPROVED" ? "Approved" : "Rejected"}
              </Badge>
              <span className="text-xs text-text-secondary">
                By membership {decision.decidedByMembershipId}
              </span>
            </div>
            <time
              className="text-xs text-text-muted"
              dateTime={decision.decidedAt}
            >
              {formatDate(decision.decidedAt)}
            </time>
          </div>
          <p className="break-words text-sm leading-6 text-text-primary">
            {decision.comment || "No comment provided."}
          </p>
        </li>
      ))}
    </ol>
  );
}

export function ApprovalDetailsPage() {
  const { taskId } = useParams();
  const [searchParams] = useSearchParams();
  const { currentUser } = useAuth();
  const queryClient = useQueryClient();
  const [decisionAction, setDecisionAction] =
    useState<ApprovalDecisionAction | null>(null);
  const [comment, setComment] = useState("");
  const [decisionNotice, setDecisionNotice] = useState("");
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
  const membershipId = selectedMembership?.membershipId ?? "";
  const selectedPermissions = selectedMembership?.permissions ?? [];
  const canRead = selectedPermissions.includes(permissions.read);
  const canDecide = selectedPermissions.includes(permissions.decide);
  const canReadWorkflow = selectedPermissions.includes(permissions.workflowRead);
  const canReadExecution = selectedPermissions.includes(
    permissions.executionRead,
  );

  const taskQuery = useQuery({
    queryKey:
      tenantId && taskId
        ? approvalQueryKeys.task(tenantId, taskId)
        : ["approvals", "unavailable", "task"],
    queryFn: () => {
      if (!tenantId || !taskId) {
        throw new Error("An active workspace and approval task are required.");
      }
      return getApprovalTask(tenantId, taskId);
    },
    enabled: Boolean(
      tenantId &&
        taskId &&
        canRead &&
        activeMemberships.length > 0 &&
        !tenantSelectionInvalid,
    ),
    retry: false,
  });
  const decisionsQuery = useQuery({
    queryKey:
      tenantId && taskId
        ? approvalQueryKeys.decisions(tenantId, taskId)
        : ["approvals", "unavailable", "decisions"],
    queryFn: () => {
      if (!tenantId || !taskId) {
        throw new Error("An active workspace and approval task are required.");
      }
      return getApprovalDecisions(tenantId, taskId);
    },
    enabled: Boolean(
      tenantId &&
        taskId &&
        canRead &&
        activeMemberships.length > 0 &&
        !tenantSelectionInvalid,
    ),
    retry: false,
  });

  const decisionMutation = useSessionMutation({
    mutationFn: ({
      targetTenantId,
      targetTaskId,
      action,
      requestComment,
    }: {
      targetTenantId: string;
      targetTaskId: string;
      action: ApprovalDecisionAction;
      requestComment: string | null;
    }) =>
      decideApprovalTask(
        targetTenantId,
        targetTaskId,
        action,
        requestComment,
      ),
    onSuccess: async (updated, variables) => {
      queryClient.setQueryData(
        approvalQueryKeys.task(
          variables.targetTenantId,
          variables.targetTaskId,
        ),
        updated,
      );
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: approvalQueryKeys.tenant(variables.targetTenantId),
        }),
        queryClient.invalidateQueries({
          queryKey: approvalQueryKeys.decisions(
            variables.targetTenantId,
            variables.targetTaskId,
          ),
        }),
      ]);
      setDecisionAction(null);
      setComment("");
      setDecisionNotice("");
    },
    onError: async (error, variables) => {
      const response = getApiErrorResponse(error);
      if (response?.status === 409) {
        setDecisionNotice(
          getApprovalErrorMessage(
            error,
            "This approval task is no longer available.",
          ),
        );
        setDecisionAction(null);
        await queryClient.invalidateQueries({
          queryKey: approvalQueryKeys.tenant(variables.targetTenantId),
        });
      }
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

  const inboxHref = tenantId
    ? `/approvals?${new URLSearchParams({ tenantId })}`
    : "/approvals";

  if (taskQuery.isPending) {
    return <ApprovalDetailsSkeleton />;
  }

  if (taskQuery.isError) {
    const response = getApiErrorResponse(taskQuery.error);
    return (
      <div className="space-y-4">
        <Link
          className="text-sm font-medium text-brand-700 hover:text-accent-primary"
          to={inboxHref}
        >
          Back to approval inbox
        </Link>
        <ErrorState
          description={getApprovalErrorMessage(
            taskQuery.error,
            "Approval details could not be loaded. Try again.",
          )}
          onRetry={() => void taskQuery.refetch()}
          title={response?.status === 403 ? "Access denied" : "Approval unavailable"}
        />
      </div>
    );
  }

  const task = taskQuery.data;
  const taskIsPending = task.status === "PENDING";
  const pastDue = isPastDue(task);
  const commentError = getApprovalFieldError(
    decisionMutation.error,
    "comment",
  );
  const mutationError = decisionMutation.isError
    ? getApprovalErrorMessage(
        decisionMutation.error,
        "The decision could not be recorded. Try again.",
      )
    : "";
  const decisions = decisionsQuery.data ?? [];

  function openDecision(action: ApprovalDecisionAction) {
    decisionMutation.reset();
    setComment("");
    setDecisionNotice("");
    setDecisionAction(action);
  }

  function submitDecision() {
    if (!tenantId || !taskId || !canDecide || !taskIsPending || !decisionAction) {
      return;
    }
    decisionMutation.mutate({
      targetTenantId: tenantId,
      targetTaskId: taskId,
      action: decisionAction,
      requestComment: comment.trim() || null,
    });
  }

  return (
    <section className="space-y-6">
      <header className="space-y-4">
        <Link
          className="text-sm font-medium text-brand-700 hover:text-accent-primary"
          to={inboxHref}
        >
          Back to approval inbox
        </Link>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-3">
              <h1 className="text-2xl font-semibold tracking-tight text-text-primary">
                Approval details
              </h1>
              <Badge aria-label={`Approval status: ${statusLabels[task.status]}`} tone={statusTone(task.status)}>
                {statusLabels[task.status]}
              </Badge>
              {pastDue ? <Badge aria-label="Due date status: past due" tone="red">Past due</Badge> : null}
            </div>
            <p className="mt-2 break-all font-mono text-sm text-text-secondary">
              {task.id}
            </p>
          </div>
          {taskIsPending && canDecide ? (
            <div className="flex flex-wrap gap-2">
              <Button onClick={() => openDecision("approve")} variant="primary">
                Approve
              </Button>
              <Button onClick={() => openDecision("reject")} variant="danger">
                Reject
              </Button>
            </div>
          ) : null}
        </div>
        {taskIsPending && !canDecide ? (
          <p className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
            Your membership does not include APPROVAL_DECIDE access.
          </p>
        ) : null}
        {task.status === "EXPIRED" ? (
          <p className="rounded-control border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            This approval task is marked expired by the backend and cannot be decided.
          </p>
        ) : null}
        {pastDue ? (
          <p className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
            The due date has passed, but the backend still reports this task as
            pending. The decision request is validated against the current
            server-side task and workflow state.
          </p>
        ) : null}
        {task.status !== "PENDING" && task.status !== "EXPIRED" ? (
          <p className="rounded-control border border-border-subtle bg-surface-raised px-4 py-3 text-sm text-text-secondary">
            This task is no longer pending, so no further decision can be submitted.
          </p>
        ) : null}
        {decisionNotice ? (
          <p className="rounded-control border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900" role="alert">
            {decisionNotice}
          </p>
        ) : null}
      </header>

      <section
        aria-labelledby="approval-information-heading"
      className="rounded-panel border border-border-subtle bg-surface-raised p-5 shadow-card sm:p-6"
      >
        <h2
          className="text-base font-semibold text-text-primary"
          id="approval-information-heading"
        >
          Approval request details
        </h2>
        <dl className="mt-5 grid grid-cols-1 gap-x-8 gap-y-5 sm:grid-cols-2 xl:grid-cols-3">
          <div className="min-w-0">
            <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">
              Workflow
            </dt>
            <dd className="mt-1 break-all text-sm">
              {canReadWorkflow && tenantId ? (
                <Link
                  className="font-mono text-brand-700 hover:text-accent-primary"
                  to={workflowHref(task.workflowDefinitionId, tenantId)}
                >
                  {task.workflowDefinitionId}
                </Link>
              ) : (
                <span className="font-mono text-text-primary">
                  {task.workflowDefinitionId}
                </span>
              )}
            </dd>
          </div>
          <div className="min-w-0">
            <dt className="text-xs font-medium uppercase tracking-wide text-slate-500">
              Workflow execution
            </dt>
            <dd className="mt-1 break-all text-sm">
              {canReadExecution && tenantId ? (
                <Link
                  className="font-mono text-brand-700 hover:text-accent-primary"
                  to={executionHref(task.workflowInstanceId, tenantId)}
                >
                  {task.workflowInstanceId}
                </Link>
              ) : (
                <span className="font-mono text-text-primary">
                  {task.workflowInstanceId}
                </span>
              )}
            </dd>
          </div>
          <MetadataItem
            label="Workflow version ID"
            value={task.workflowVersionId}
          />
          <MetadataItem
            label="Step execution ID"
            value={task.stepExecutionId}
          />
          <MetadataItem
            label="Requested by membership ID"
            value={task.requestedByMembershipId}
          />
          <MetadataItem
            label="Assigned to"
            value={assignmentLabel(task, membershipId)}
          />
          <MetadataItem label="Created" value={formatDate(task.createdAt)} />
          <MetadataItem label="Due" value={formatDate(task.dueAt)} />
          <MetadataItem label="Decided" value={formatDate(task.decidedAt)} />
        </dl>
      </section>

      <section className="rounded-panel border border-border-subtle bg-surface p-5">
        <h2 className="text-sm font-semibold text-text-primary">
          Approval context
        </h2>
        <p className="mt-2 text-sm leading-6 text-text-secondary">
          The approval API returns workflow, execution, requester, step, and
          assignment identifiers, but no requester display name or approval-step
          context. Use the workflow execution reference above to inspect run
          details when your membership also has WORKFLOW_RUN_READ.
        </p>
      </section>

      <section
        aria-labelledby="approval-decisions-heading"
        className="rounded-panel border border-border-subtle bg-surface-raised p-5 shadow-card sm:p-6"
      >
        <div className="mb-4">
          <h2
            className="text-base font-semibold text-text-primary"
            id="approval-decisions-heading"
          >
            Decision history
          </h2>
          <p className="mt-1 text-sm text-text-secondary">
            Recorded decisions include the deciding membership, timestamp, and optional comment.
          </p>
        </div>
        {decisionsQuery.isPending ? (
          <div
            aria-label="Loading decision history"
            className="h-28 animate-pulse rounded-control bg-surface"
            role="status"
          />
        ) : decisionsQuery.isError ? (
          <ErrorState
            description={getApprovalErrorMessage(
              decisionsQuery.error,
              "Decision history could not be loaded.",
            )}
            onRetry={() => void decisionsQuery.refetch()}
            title="Decision history unavailable"
          />
        ) : (
          <DecisionHistory decisions={decisions} />
        )}
      </section>

      <Dialog
        description={
          decisionAction === "approve"
            ? "This records an approval and resumes the workflow."
            : "This records a rejection and fails the workflow."
        }
        onClose={() => {
          if (!decisionMutation.isPending) setDecisionAction(null);
        }}
        open={decisionAction !== null}
        title={
          decisionAction === "approve"
            ? "Approve this task?"
            : "Reject this task?"
        }
      >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <label
              className="block text-sm font-medium text-text-primary"
              htmlFor="approval-decision-comment"
            >
              Comment (optional)
            </label>
            <textarea
              aria-describedby={
                commentError
                  ? "approval-decision-comment-error"
                  : "approval-decision-comment-hint"
              }
              aria-invalid={Boolean(commentError)}
              className="min-h-28 w-full resize-y rounded-control border border-border-strong bg-surface px-3 py-2 text-sm text-text-primary shadow-sm outline-none transition-colors focus:border-accent-primary focus:ring-2 focus:ring-brand-100"
              disabled={decisionMutation.isPending}
              id="approval-decision-comment"
              maxLength={2000}
              onChange={(event) => setComment(event.target.value)}
              value={comment}
            />
            <p
              className={`text-xs ${commentError ? "text-red-600" : "text-text-muted"}`}
              id={
                commentError
                  ? "approval-decision-comment-error"
                  : "approval-decision-comment-hint"
              }
              role={commentError ? "alert" : undefined}
            >
              {commentError ??
                `${comment.length}/2000 characters. Whitespace-only comments are stored as absent.`}
            </p>
          </div>
          {mutationError ? (
            <p className="text-sm text-red-700" role="alert">
              {mutationError}
            </p>
          ) : null}
          <div className="flex flex-wrap justify-end gap-2">
            <Button
              disabled={decisionMutation.isPending}
              onClick={() => setDecisionAction(null)}
              variant="secondary"
            >
              Cancel
            </Button>
            <Button
              disabled={decisionMutation.isPending}
              onClick={submitDecision}
              variant={decisionAction === "reject" ? "danger" : "primary"}
            >
              {decisionMutation.isPending
                ? "Submitting…"
                : decisionAction === "approve"
                  ? "Confirm approval"
                  : "Confirm rejection"}
            </Button>
          </div>
        </div>
      </Dialog>
    </section>
  );
}
