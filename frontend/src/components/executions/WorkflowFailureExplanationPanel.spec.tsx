// @vitest-environment jsdom

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import "@testing-library/jest-dom/vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  explainWorkflowFailure,
  getWorkflowExecutionEvidence,
  type WorkflowAiFailureExplanationResponse,
  type WorkflowExecutionEvidence,
} from "../../lib/execution-api";
import { WorkflowFailureExplanationPanel } from "./WorkflowFailureExplanationPanel";

vi.mock("../../lib/execution-api", () => ({
  executionQueryKeys: { steps: (tenantId: string, instanceId: string) => ["steps", tenantId, instanceId] },
  getWorkflowExecutionEvidence: vi.fn(),
  explainWorkflowFailure: vi.fn(),
}));

const evidence: WorkflowExecutionEvidence = {
  instanceId: "instance-1",
  workflowVersionId: "version-1",
  workflowVersionNumber: 3,
  status: "FAILED",
  historyTruncated: false,
  steps: [
    {
      evidenceId: "step-evidence-1",
      stepKey: "approval",
      stepName: "Manager approval",
      stepType: "APPROVAL",
      executionStatus: "FAILED",
      startedAt: "2026-01-01T10:00:00Z",
      completedAt: "2026-01-01T10:01:00Z",
      attemptCount: 2,
      errorCode: "RETRY_EXHAUSTED",
      failureCategory: "RETRY_EXHAUSTED",
      retryable: false,
      errorMessage: "The maximum number of execution attempts was reached.",
      attempts: [
        {
          evidenceId: "attempt-evidence-1",
          attemptNumber: 1,
          status: "FAILED",
          errorCode: "APPROVER_NOT_FOUND",
          failureCategory: "APPLICATION_ERROR",
          retryable: true,
          errorMessage: "No active approver was found.",
          startedAt: "2026-01-01T10:00:00Z",
          finishedAt: "2026-01-01T10:00:10Z",
        },
      ],
    },
  ],
};

const answer: WorkflowAiFailureExplanationResponse = {
  evidence,
  explanation: "The approval step could not resolve an active approver.",
  confirmedFacts: ["The stored attempt error code is APPROVER_NOT_FOUND."],
  possibleCauses: ["Hypothesis: the approver assignment is no longer active."],
  correctiveSuggestions: ["Review the configured approval assignment."],
  referencedEvidenceIds: ["attempt-evidence-1"],
  limitations: ["No external service logs were provided."],
};

function renderPanel() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <WorkflowFailureExplanationPanel tenantId="tenant-1" instanceId="instance-1" />
    </QueryClientProvider>,
  );
}

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe("WorkflowFailureExplanationPanel", () => {
  it("renders persisted evidence separately from confirmed facts and AI hypotheses", async () => {
    vi.mocked(getWorkflowExecutionEvidence).mockResolvedValue(evidence);
    vi.mocked(explainWorkflowFailure).mockResolvedValue(answer);
    const user = userEvent.setup();
    renderPanel();

    expect(await screen.findByText("Manager approval")).toBeVisible();
    expect(screen.getAllByText("RETRY_EXHAUSTED")).toHaveLength(2);
    await user.click(screen.getByText("View 1 attempt"));
    expect(screen.getByText("Attempt 1")).toBeVisible();
    await user.type(screen.getByLabelText("Ask a question or follow up"), "Why did it fail?");
    await user.click(screen.getByRole("button", { name: "Ask AI Assistant" }));

    expect(await screen.findByText("The stored attempt error code is APPROVER_NOT_FOUND.")).toBeVisible();
    expect(screen.getByText("Hypothesis: the approver assignment is no longer active.")).toBeVisible();
    expect(screen.getByText("attempt-evidence-1")).toBeVisible();
    expect(screen.queryByRole("button", { name: /retry execution/i })).not.toBeInTheDocument();
  });

  it("allows follow-up questions and prevents duplicate submissions while loading", async () => {
    vi.mocked(getWorkflowExecutionEvidence).mockResolvedValue(evidence);
    const completeRequests: Array<(value: WorkflowAiFailureExplanationResponse) => void> = [];
    vi.mocked(explainWorkflowFailure).mockImplementation(
      () => new Promise((resolve) => { completeRequests.push(resolve); }),
    );
    const user = userEvent.setup();
    renderPanel();

    const input = await screen.findByLabelText("Ask a question or follow up");
    await user.type(input, "What is known?");
    await user.click(screen.getByRole("button", { name: "Ask AI Assistant" }));
    expect(screen.getByRole("button", { name: "Generating explanation…" })).toBeDisabled();
    expect(screen.getByRole("status")).toHaveTextContent("Preparing an evidence-based explanation");

    completeRequests[0](answer);
    expect(await screen.findByText("The approval step could not resolve an active approver.")).toBeVisible();
    await waitFor(() => expect(input).toBeEnabled());
    await user.type(input, "What should I inspect?");
    await user.click(screen.getByRole("button", { name: "Ask AI Assistant" }));
    expect(explainWorkflowFailure).toHaveBeenCalledTimes(2);
    await waitFor(() => expect(completeRequests).toHaveLength(2));
    completeRequests[1]({ ...answer, explanation: "Inspect the approval assignment configuration." });
    expect(await screen.findByText("Inspect the approval assignment configuration.")).toBeVisible();
  });

  it("shows missing evidence and offers a retry after an AI request fails", async () => {
    vi.mocked(getWorkflowExecutionEvidence).mockResolvedValue({ ...evidence, steps: [] });
    vi.mocked(explainWorkflowFailure)
      .mockRejectedValueOnce(new Error("internal stack trace"))
      .mockResolvedValueOnce(answer);
    const user = userEvent.setup();
    renderPanel();

    expect(await screen.findByText("No step evidence available")).toBeVisible();
    await user.type(screen.getByLabelText("Ask a question or follow up"), "Why?");
    await user.click(screen.getByRole("button", { name: "Ask AI Assistant" }));
    expect(await screen.findByRole("alert")).toBeVisible();
    expect(screen.queryByText("internal stack trace")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Retry explanation request" }));
    expect(await screen.findByText("The approval step could not resolve an active approver.")).toBeVisible();
  });
});
