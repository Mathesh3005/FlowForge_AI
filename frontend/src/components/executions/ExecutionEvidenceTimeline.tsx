import { useQuery } from "@tanstack/react-query";
import { Badge, EmptyState, ErrorState, LoadingState } from "../ui";
import { getExecutionErrorMessage } from "../../lib/execution-errors";
import {
  executionQueryKeys,
  getWorkflowExecutionEvidence,
  type WorkflowExecutionEvidence,
  type WorkflowFailureCategory,
  type WorkflowStepAttemptEvidence,
  type WorkflowStepExecutionEvidence,
} from "../../lib/execution-api";

function statusTone(
  status: string,
): "neutral" | "blue" | "green" | "amber" | "red" {
  switch (status.toUpperCase()) {
    case "SUCCEEDED":
    case "COMPLETED":
    case "SUCCESS":
      return "green";
    case "RUNNING":
      return "blue";
    case "PENDING":
    case "WAITING":
    case "WAITING_FOR_APPROVAL":
      return "amber";
    case "FAILED":
    case "TIMED_OUT":
      return "red";
    default:
      return "neutral";
  }
}

function statusDotClass(status: string) {
  switch (statusTone(status)) {
    case "green":
      return "bg-green-600";
    case "red":
      return "bg-red-600";
    case "blue":
      return "bg-blue-600";
    case "amber":
      return "bg-amber-600";
    default:
      return "bg-slate-400";
  }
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

function FailureMetadata({
  errorCode,
  failureCategory,
  retryable,
}: {
  errorCode: string | null;
  failureCategory: WorkflowFailureCategory | null;
  retryable: boolean | null;
}) {
  if (!errorCode && !failureCategory && retryable === null) return null;

  return (
    <dl className="mt-4 grid grid-cols-1 gap-3 rounded-control border border-border-subtle bg-surface-raised p-3 text-sm sm:grid-cols-3">
      {errorCode ? (
        <div className="min-w-0">
          <dt className="text-xs text-text-muted">Error code</dt>
          <dd className="mt-1 break-all font-mono text-text-primary">{errorCode}</dd>
        </div>
      ) : null}
      {failureCategory ? (
        <div>
          <dt className="text-xs text-text-muted">Failure category</dt>
          <dd className="mt-1 text-text-primary">{failureCategory}</dd>
        </div>
      ) : null}
      {retryable !== null ? (
        <div>
          <dt className="text-xs text-text-muted">Retryable</dt>
          <dd className="mt-1 text-text-primary">{retryable ? "Yes" : "No"}</dd>
        </div>
      ) : null}
    </dl>
  );
}

function AttemptTimeline({ attempt }: { attempt: WorkflowStepAttemptEvidence }) {
  return (
    <li className="border-l border-border-subtle pl-4">
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-sm font-medium text-text-primary">
          Attempt {attempt.attemptNumber}
        </span>
        <Badge aria-label={`Attempt status: ${attempt.status}`} tone={statusTone(attempt.status)}>
          {attempt.status}
        </Badge>
        {attempt.errorCode ? (
          <code className="break-all text-xs text-text-secondary">{attempt.errorCode}</code>
        ) : null}
        {attempt.failureCategory ? (
          <span className="text-xs text-text-secondary">{attempt.failureCategory}</span>
        ) : null}
        {attempt.retryable !== null ? (
          <span className="text-xs text-text-secondary">
            {attempt.retryable ? "Retryable" : "Not retryable"}
          </span>
        ) : null}
      </div>
      <p className="mt-1 text-xs text-text-muted">
        {formatDate(attempt.startedAt)}
        {attempt.finishedAt ? ` — ${formatDate(attempt.finishedAt)}` : " — In progress"}
      </p>
      {attempt.errorMessage ? (
        <p className="mt-2 text-sm leading-6 text-text-secondary">{attempt.errorMessage}</p>
      ) : null}
      <p className="mt-1 break-all font-mono text-xs text-text-muted">
        Evidence: {attempt.evidenceId}
      </p>
    </li>
  );
}

function StepCard({
  step,
  isLast,
}: {
  step: WorkflowStepExecutionEvidence;
  isLast: boolean;
}) {
  return (
    <li className="grid grid-cols-[1.25rem_minmax(0,1fr)] gap-3">
      <div aria-hidden="true" className="relative flex justify-center">
        <span
          className={`mt-4 size-3 rounded-full ring-4 ring-surface ${statusDotClass(step.executionStatus)}`}
        />
        {!isLast ? (
          <span className="absolute top-8 -bottom-4 w-px bg-border-subtle" />
        ) : null}
      </div>
      <article className="min-w-0 rounded-panel border border-border-subtle bg-surface p-4 shadow-card sm:p-5">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0">
            <h3 className="break-words text-sm font-semibold text-text-primary">
              {step.stepName}
            </h3>
            <p className="mt-1 break-all font-mono text-xs text-text-muted">
              {step.stepKey} <span aria-hidden="true">·</span> {step.stepType}
            </p>
          </div>
          <Badge
            aria-label={`Step status: ${step.executionStatus}`}
            className="self-start"
            tone={statusTone(step.executionStatus)}
          >
            {step.executionStatus}
          </Badge>
        </div>

        <div className="mt-4 flex flex-wrap gap-x-5 gap-y-2 text-xs text-text-secondary">
          <span>Started: {formatDate(step.startedAt)}</span>
          <span>Completed: {formatDate(step.completedAt)}</span>
          <span>
            {step.attemptCount} recorded attempt{step.attemptCount === 1 ? "" : "s"}
          </span>
        </div>

        <FailureMetadata
          errorCode={step.errorCode}
          failureCategory={step.failureCategory}
          retryable={step.retryable}
        />
        {step.errorMessage ? (
          <p className="mt-4 rounded-control border border-red-200 bg-red-50 px-3 py-2 text-sm leading-6 text-red-800">
            {step.errorMessage}
          </p>
        ) : null}
        {step.attempts.length > 0 ? (
          <details className="mt-4">
            <summary className="w-fit cursor-pointer rounded-control text-sm font-medium text-brand-700 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600">
              View {step.attempts.length} attempt{step.attempts.length === 1 ? "" : "s"}
            </summary>
            <ol className="mt-4 space-y-4 pl-1">
              {step.attempts.map((attempt) => (
                <AttemptTimeline attempt={attempt} key={attempt.evidenceId} />
              ))}
            </ol>
          </details>
        ) : null}
      </article>
    </li>
  );
}

export function ExecutionEvidenceTimeline({
  evidence,
}: {
  evidence: WorkflowExecutionEvidence;
}) {
  const failedSteps = evidence.steps.filter(
    (step) => step.executionStatus.toUpperCase() === "FAILED",
  );

  return (
    <section
      aria-label="Step execution timeline"
      className="space-y-4 rounded-panel border border-border-subtle bg-surface-raised p-4 shadow-card sm:p-5"
    >
      <header className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <h2 className="text-base font-semibold text-text-primary">
            Step execution timeline
          </h2>
          <p className="mt-1 text-sm text-text-secondary">
            Persisted step evidence for workflow version {evidence.workflowVersionNumber}.
          </p>
        </div>
        <Badge
          aria-label={`Execution status: ${evidence.status}`}
          className="self-start"
          tone={statusTone(evidence.status)}
        >
          {evidence.status}
        </Badge>
      </header>

      {failedSteps.length > 0 ? (
        <p className="rounded-control border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
          Failed step{failedSteps.length === 1 ? "" : "s"}:{" "}
          {failedSteps.map((step) => step.stepName).join(", ")}
        </p>
      ) : null}

      {evidence.steps.length === 0 ? (
        <EmptyState
          description="The execution API has not recorded step-level evidence for this run."
          title="No step evidence available"
        />
      ) : (
        <ol className="space-y-4" aria-label="Execution steps">
          {evidence.steps.map((step, index) => (
            <StepCard
              isLast={index === evidence.steps.length - 1}
              key={step.evidenceId}
              step={step}
            />
          ))}
        </ol>
      )}

      {evidence.historyTruncated ? (
        <p
          className="rounded-control border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-900"
          role="status"
        >
          This evidence view is bounded; some step or attempt history is not shown.
        </p>
      ) : null}
    </section>
  );
}

export function WorkflowExecutionTimeline({
  tenantId,
  instanceId,
}: {
  tenantId: string;
  instanceId: string;
}) {
  const evidenceQuery = useQuery({
    queryKey: executionQueryKeys.steps(tenantId, instanceId),
    queryFn: () => getWorkflowExecutionEvidence(tenantId, instanceId),
  });

  if (evidenceQuery.isPending) {
    return <LoadingState label="Loading persisted step execution evidence…" />;
  }

  if (evidenceQuery.isError) {
    return (
      <ErrorState
        description={getExecutionErrorMessage(
          evidenceQuery.error,
          "Step execution evidence could not be loaded.",
        )}
        onRetry={() => void evidenceQuery.refetch()}
        title="Execution timeline unavailable"
      />
    );
  }

  return <ExecutionEvidenceTimeline evidence={evidenceQuery.data} />;
}
