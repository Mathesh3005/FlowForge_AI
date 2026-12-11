import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { useSessionMutation } from "../../app/session-mutation";
import { Button, ErrorState, LoadingState } from "../ui";
import { getExecutionErrorMessage } from "../../lib/execution-errors";
import {
  explainWorkflowFailure,
  executionQueryKeys,
  getWorkflowExecutionEvidence,
  type WorkflowAiFailureExplanationResponse,
  type WorkflowExecutionEvidence,
  type WorkflowStepExecutionEvidence,
} from "../../lib/execution-api";

interface WorkflowFailureExplanationPanelProps {
  tenantId: string;
  instanceId: string;
}

interface FailureConversationTurn {
  question: string;
  response: WorkflowAiFailureExplanationResponse;
}

function EvidenceList({ title, items }: { title: string; items: string[] }) {
  if (items.length === 0) return null;
  return (
    <div>
      <h5 className="text-xs font-semibold uppercase tracking-wide text-slate-600">
        {title}
      </h5>
      <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-slate-700">
        {items.map((item, index) => (
          <li key={`${index}-${item}`}>{item}</li>
        ))}
      </ul>
    </div>
  );
}

function StepEvidence({ step }: { step: WorkflowStepExecutionEvidence }) {
  return (
    <li className="rounded-control border border-slate-200 bg-white p-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h4 className="font-medium text-slate-900">{step.stepName}</h4>
          <p className="font-mono text-xs text-slate-500">
            {step.stepKey} · {step.stepType}
          </p>
        </div>
        <span className="rounded-full bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-700">
          {step.executionStatus}
        </span>
      </div>
      {step.errorCode ? (
        <dl className="mt-3 grid grid-cols-1 gap-2 text-sm sm:grid-cols-3">
          <div>
            <dt className="text-xs text-slate-500">Persisted error code</dt>
            <dd className="font-mono text-slate-800">{step.errorCode}</dd>
          </div>
          <div>
            <dt className="text-xs text-slate-500">Failure category</dt>
            <dd className="text-slate-800">{step.failureCategory ?? "Unknown"}</dd>
          </div>
          <div>
            <dt className="text-xs text-slate-500">Retryable</dt>
            <dd className="text-slate-800">
              {step.retryable === null ? "Not recorded" : step.retryable ? "Yes" : "No"}
            </dd>
          </div>
        </dl>
      ) : null}
      {step.errorMessage ? (
        <p className="mt-3 text-sm text-slate-700">{step.errorMessage}</p>
      ) : null}
      <p className="mt-3 text-xs text-slate-500">
        {step.attemptCount} recorded attempt{step.attemptCount === 1 ? "" : "s"}
      </p>
      {step.attempts.length > 0 ? (
        <ol className="mt-2 space-y-2 border-l border-slate-200 pl-4">
          {step.attempts.map((attempt) => (
            <li className="text-sm" key={attempt.evidenceId}>
              <div className="flex flex-wrap gap-x-2 gap-y-1 text-slate-700">
                <span className="font-medium">Attempt {attempt.attemptNumber}</span>
                <span>{attempt.status}</span>
                {attempt.errorCode ? <code>{attempt.errorCode}</code> : null}
                {attempt.failureCategory ? <span>{attempt.failureCategory}</span> : null}
                {attempt.retryable !== null ? (
                  <span>{attempt.retryable ? "retryable" : "not retryable"}</span>
                ) : null}
              </div>
              {attempt.errorMessage ? (
                <p className="mt-1 text-slate-600">{attempt.errorMessage}</p>
              ) : null}
              <p className="mt-1 font-mono text-xs text-slate-400">
                Evidence: {attempt.evidenceId}
              </p>
            </li>
          ))}
        </ol>
      ) : null}
    </li>
  );
}

function ExecutionEvidence({ evidence }: { evidence: WorkflowExecutionEvidence }) {
  const failedSteps = evidence.steps.filter((step) => step.executionStatus === "FAILED");
  return (
    <section aria-label="Persisted execution evidence" className="space-y-4">
      <div className="rounded-control border border-slate-200 bg-slate-50 p-4">
        <h3 className="text-sm font-semibold text-slate-900">Actual execution status</h3>
        <p className="mt-1 text-sm text-slate-700">
          {evidence.status} · pinned workflow version {evidence.workflowVersionNumber}
        </p>
        {failedSteps.length > 0 ? (
          <p className="mt-2 text-sm font-medium text-red-800">
            Failed step{failedSteps.length === 1 ? "" : "s"}: {failedSteps.map((step) => step.stepName).join(", ")}
          </p>
        ) : null}
      </div>
      {evidence.steps.length === 0 ? (
        <p className="text-sm text-slate-600">
          No persisted step execution evidence is available for this failed workflow.
        </p>
      ) : (
        <ul className="space-y-3">
          {evidence.steps.map((step) => <StepEvidence key={step.evidenceId} step={step} />)}
        </ul>
      )}
      {evidence.historyTruncated ? (
        <p className="text-sm text-amber-800" role="status">
          This evidence view is bounded; some step or attempt history is not shown.
        </p>
      ) : null}
    </section>
  );
}

function FailureAnswer({ turn }: { turn: FailureConversationTurn }) {
  const { response } = turn;
  return (
    <article className="space-y-4 rounded-control border border-brand-200 bg-brand-50 p-4">
      <div>
        <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Your question</p>
        <p className="mt-1 text-sm text-slate-800">{turn.question}</p>
      </div>
      <div>
        <p className="text-xs font-semibold uppercase tracking-wide text-brand-800">AI-generated explanation</p>
        <p className="mt-1 whitespace-pre-wrap text-sm leading-6 text-slate-800">{response.explanation}</p>
      </div>
      <EvidenceList title="Confirmed facts · persisted evidence" items={response.confirmedFacts} />
      <EvidenceList
        title="Possible causes · AI hypotheses, not confirmed facts"
        items={response.possibleCauses}
      />
      <EvidenceList
        title="Corrective suggestions · informational only"
        items={response.correctiveSuggestions}
      />
      <EvidenceList title="Limitations and uncertainty" items={response.limitations} />
      {response.referencedEvidenceIds.length > 0 ? (
        <div>
          <h5 className="text-xs font-semibold uppercase tracking-wide text-slate-600">Referenced evidence</h5>
          <ul className="mt-2 flex flex-wrap gap-2">
            {response.referencedEvidenceIds.map((id) => (
              <li className="rounded bg-white px-2 py-1 font-mono text-xs text-slate-700" key={id}>{id}</li>
            ))}
          </ul>
        </div>
      ) : null}
    </article>
  );
}

export function WorkflowFailureExplanationPanel({
  tenantId,
  instanceId,
}: WorkflowFailureExplanationPanelProps) {
  const [question, setQuestion] = useState("");
  const [lastQuestion, setLastQuestion] = useState("");
  const [conversation, setConversation] = useState<FailureConversationTurn[]>([]);
  const evidenceQuery = useQuery({
    queryKey: executionQueryKeys.steps(tenantId, instanceId),
    queryFn: () => getWorkflowExecutionEvidence(tenantId, instanceId),
  });
  const explanationMutation = useSessionMutation({
    mutationFn: explainWorkflowFailure,
    onSuccess: (response, variables) => {
      setConversation((previous) => [...previous, { question: variables.question, response }]);
      setLastQuestion("");
      setQuestion("");
    },
    onError: (_error, variables) => setLastQuestion(variables.question),
  });

  function submitQuestion(submittedQuestion: string) {
    const normalized = submittedQuestion.trim();
    if (!normalized || explanationMutation.isPending) return;
    setLastQuestion(normalized);
    explanationMutation.mutate({ tenantId, instanceId, question: normalized });
  }

  const evidenceError = evidenceQuery.isError
    ? getExecutionErrorMessage(evidenceQuery.error, "Execution evidence could not be loaded.")
    : "";
  const explanationError = explanationMutation.isError
    ? getExecutionErrorMessage(
        explanationMutation.error,
        "The failure explanation could not be generated. Try again.",
      )
    : "";

  return (
    <section className="space-y-5 rounded-panel border border-slate-200 bg-white p-5 shadow-card">
      <div>
        <h2 className="text-base font-semibold text-slate-900">AI failure explanation</h2>
        <p className="mt-1 text-sm leading-6 text-slate-600">
          Answers are AI-generated from this failed execution’s pinned workflow definition and persisted evidence. Facts and hypotheses are shown separately; explanations never retry or modify a workflow.
        </p>
      </div>
      {evidenceQuery.isPending ? <LoadingState label="Loading persisted step and attempt evidence…" /> : null}
      {evidenceQuery.isError ? (
        <ErrorState description={evidenceError} onRetry={() => void evidenceQuery.refetch()} title="Evidence unavailable" />
      ) : null}
      {evidenceQuery.data ? <ExecutionEvidence evidence={evidenceQuery.data} /> : null}
      {conversation.map((turn, index) => <FailureAnswer key={`${index}-${turn.question}`} turn={turn} />)}
      {explanationError ? (
        <div className="space-y-2" role="alert">
          <p className="text-sm text-red-700">{explanationError}</p>
          <Button
            disabled={explanationMutation.isPending}
            onClick={() => submitQuestion(lastQuestion)}
            variant="secondary"
          >
            Retry explanation request
          </Button>
        </div>
      ) : null}
      <form
        className="space-y-3 border-t border-slate-200 pt-4"
        onSubmit={(event) => {
          event.preventDefault();
          submitQuestion(question);
        }}
      >
        <label className="block text-sm font-medium text-slate-800" htmlFor="failure-question">
          Ask a question or follow up
        </label>
        <textarea
          className="min-h-24 w-full rounded-control border border-slate-300 px-3 py-2 text-sm text-slate-900 focus:border-brand-500 focus:outline-none focus:ring-2 focus:ring-brand-200 disabled:bg-slate-100"
          disabled={explanationMutation.isPending}
          id="failure-question"
          maxLength={2_000}
          onChange={(event) => setQuestion(event.target.value)}
          placeholder="Why did this workflow fail?"
          value={question}
        />
        <div className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-xs text-slate-500">Do not include credentials or other sensitive information.</p>
          <Button disabled={explanationMutation.isPending || !question.trim()} type="submit">
            {explanationMutation.isPending ? "Generating explanation…" : "Ask AI Assistant"}
          </Button>
        </div>
      </form>
      {explanationMutation.isPending ? (
        <p className="text-sm text-slate-600" role="status">Preparing an evidence-based explanation…</p>
      ) : null}
    </section>
  );
}
