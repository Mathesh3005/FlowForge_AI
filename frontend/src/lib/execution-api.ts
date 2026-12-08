import { apiClient } from "./api-client";
import {
  executionStatuses,
  type ExecutionStatus,
  type ExecutionStatusCount,
  type WorkflowInstanceSummary,
} from "./dashboard-api";
import type { PageResponse } from "./workflow-api";

export interface ExecutionListParams {
  page: number;
  size: number;
  status?: ExecutionStatus;
  workflowId?: string;
}

export interface WorkflowInstanceDetail extends WorkflowInstanceSummary {
  inputData: Record<string, unknown>;
  contextData: Record<string, unknown>;
  outputData: Record<string, unknown> | null;
  correlationId: string;
}

export type WorkflowFailureCategory =
  | "APPLICATION_ERROR"
  | "INFRASTRUCTURE_ERROR"
  | "TIMEOUT"
  | "RETRY_EXHAUSTED"
  | "APPROVAL_REJECTED"
  | "UNKNOWN";

export interface WorkflowStepAttemptEvidence {
  evidenceId: string;
  attemptNumber: number;
  status: "RUNNING" | "SUCCEEDED" | "FAILED" | "TIMED_OUT" | "CANCELLED";
  errorCode: string | null;
  failureCategory: WorkflowFailureCategory | null;
  retryable: boolean | null;
  errorMessage: string | null;
  startedAt: string;
  finishedAt: string | null;
}

export interface WorkflowStepExecutionEvidence {
  evidenceId: string;
  stepKey: string;
  stepName: string;
  stepType: string;
  executionStatus: string;
  startedAt: string | null;
  completedAt: string | null;
  attemptCount: number;
  errorCode: string | null;
  failureCategory: WorkflowFailureCategory | null;
  retryable: boolean | null;
  errorMessage: string | null;
  attempts: WorkflowStepAttemptEvidence[];
}

export interface WorkflowExecutionEvidence {
  instanceId: string;
  workflowVersionId: string;
  workflowVersionNumber: number;
  status: ExecutionStatus;
  steps: WorkflowStepExecutionEvidence[];
  historyTruncated: boolean;
}

export interface WorkflowAiFailureExplanationResponse {
  evidence: WorkflowExecutionEvidence;
  explanation: string;
  confirmedFacts: string[];
  possibleCauses: string[];
  correctiveSuggestions: string[];
  referencedEvidenceIds: string[];
  limitations: string[];
}

export interface ExplainWorkflowFailureRequest {
  tenantId: string;
  instanceId: string;
  question: string;
}

export const executionQueryKeys = {
  tenant: (tenantId: string) => ["executions", tenantId] as const,
  list: (tenantId: string, params: ExecutionListParams) =>
    ["executions", tenantId, "list", params] as const,
  detail: (tenantId: string, instanceId: string) =>
    ["executions", tenantId, "detail", instanceId] as const,
  steps: (tenantId: string, instanceId: string) =>
    ["executions", tenantId, "steps", instanceId] as const,
  counts: (tenantId: string) =>
    ["executions", tenantId, "counts"] as const,
};

function tenantPath(tenantId: string) {
  return `/tenants/${encodeURIComponent(tenantId)}/workflow-instances`;
}

export async function listWorkflowInstances(
  tenantId: string,
  params: ExecutionListParams,
): Promise<PageResponse<WorkflowInstanceSummary>> {
  const response = await apiClient.get<PageResponse<WorkflowInstanceSummary>>(
    tenantPath(tenantId),
    { params },
  );
  return response.data;
}

export async function getWorkflowInstance(
  tenantId: string,
  instanceId: string,
): Promise<WorkflowInstanceDetail> {
  const response = await apiClient.get<WorkflowInstanceDetail>(
    `${tenantPath(tenantId)}/${encodeURIComponent(instanceId)}`,
  );
  return response.data;
}

export async function getWorkflowExecutionEvidence(
  tenantId: string,
  instanceId: string,
): Promise<WorkflowExecutionEvidence> {
  const response = await apiClient.get<WorkflowExecutionEvidence>(
    `${tenantPath(tenantId)}/${encodeURIComponent(instanceId)}/steps`,
  );
  return response.data;
}

export async function explainWorkflowFailure({
  tenantId,
  instanceId,
  question,
}: ExplainWorkflowFailureRequest): Promise<WorkflowAiFailureExplanationResponse> {
  const response = await apiClient.post<WorkflowAiFailureExplanationResponse>(
    `${tenantPath(tenantId)}/${encodeURIComponent(instanceId)}/ai-failure-explanation`,
    { question },
  );
  return response.data;
}

export async function cancelWorkflowInstance(
  tenantId: string,
  instanceId: string,
): Promise<WorkflowInstanceDetail> {
  const response = await apiClient.post<WorkflowInstanceDetail>(
    `${tenantPath(tenantId)}/${encodeURIComponent(instanceId)}/cancel`,
  );
  return response.data;
}

export async function getExecutionStatusCounts(
  tenantId: string,
): Promise<ExecutionStatusCount[]> {
  return Promise.all(
    executionStatuses.map(async (status) => {
      const page = await listWorkflowInstances(tenantId, {
        page: 0,
        size: 1,
        status,
      });
      return { status, count: page.totalElements };
    }),
  );
}
