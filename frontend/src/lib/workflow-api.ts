import { apiClient } from "./api-client";

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export type WorkflowStatus = "DRAFT" | "PUBLISHED" | "ARCHIVED";
export type WorkflowVersionStatus = "DRAFT" | "PUBLISHED" | "RETIRED";
export type WorkflowStepType =
  | "START"
  | "TASK"
  | "CONDITION"
  | "APPROVAL"
  | "END";
export type WorkflowSortField = "name" | "status" | "createdAt" | "updatedAt";
export type SortDirection = "asc" | "desc";

export interface WorkflowSummary {
  id: string;
  tenantId: string;
  name: string;
  description: string | null;
  status: WorkflowStatus;
  currentPublishedVersionId: string | null;
  latestVersionNumber: number;
  createdAt: string;
  updatedAt: string;
}

export interface WorkflowVersionSummary {
  id: string;
  versionNumber: number;
  status: WorkflowVersionStatus;
  triggerType: string;
  publishedAt: string | null;
  createdAt: string;
}

export interface WorkflowDetail extends WorkflowSummary {
  versions: WorkflowVersionSummary[];
}

export interface WorkflowStep {
  id: string;
  stepKey: string;
  name: string;
  type: WorkflowStepType;
  configuration: Record<string, unknown>;
  positionX: number | null;
  positionY: number | null;
  createdAt: string;
}

export interface WorkflowTransition {
  id: string;
  sourceStepId: string;
  sourceStepKey: string | null;
  targetStepId: string;
  targetStepKey: string | null;
  condition: Record<string, unknown> | null;
  priority: number;
  createdAt: string;
}

export interface WorkflowVersionDetail {
  id: string;
  workflowId: string;
  versionNumber: number;
  status: WorkflowVersionStatus;
  triggerType: string;
  inputSchema: Record<string, unknown>;
  definitionMetadata: Record<string, unknown>;
  createdByMembershipId: string;
  publishedByMembershipId: string | null;
  publishedAt: string | null;
  createdAt: string;
  steps: WorkflowStep[];
  transitions: WorkflowTransition[];
}

export interface WorkflowMetadataRequest {
  name: string;
  description: string | null;
}

export interface WorkflowCreateRequest extends WorkflowMetadataRequest {
  triggerType: "MANUAL";
}

export interface WorkflowListParams {
  page: number;
  size: number;
  sort: WorkflowSortField;
  direction: SortDirection;
  search?: string;
  status?: WorkflowStatus;
}

export interface WorkflowStepDefinition {
  stepKey: string;
  name: string;
  type: WorkflowStepType;
  configuration: Record<string, unknown>;
  positionX: number | null;
  positionY: number | null;
}

export interface WorkflowTransitionDefinition {
  sourceStepKey: string;
  targetStepKey: string;
  condition: Record<string, unknown> | null;
  priority: number;
}

export interface WorkflowDefinitionUpdateRequest {
  triggerType: string;
  inputSchema: Record<string, unknown>;
  definitionMetadata: Record<string, unknown>;
  steps: WorkflowStepDefinition[];
  transitions: WorkflowTransitionDefinition[];
}

export interface WorkflowAiGenerationRequest {
  prompt: string;
  approvalRoleCode?: string;
}

export type WorkflowAiGenerationResponse = WorkflowVersionDetail;

export interface WorkflowAiAssistantRequest {
  question: string;
  versionId?: string;
}

export interface WorkflowAiAssistantResponse {
  answer: string;
  keyPoints: string[];
  referencedStepKeys: string[];
  limitations: string[];
}

export interface WorkflowAnalyticsParams {
  from: string;
  to: string;
  versionId?: string;
  page?: number;
  size?: number;
}

export interface WorkflowAnalyticsResponse {
  workflowId: string;
  window: { from: string; to: string; asOf: string; trendInterval: "day" | "week" };
  cohortDefinition: string;
  sampleCounts: {
    totalExecutions: number;
    completed: number;
    failed: number;
    cancelled: number;
    active: number;
  };
  workflowDuration: {
    averageMetricId: string;
    averageMs: number | null;
    minimumMetricId: string;
    minimumMs: number | null;
    maximumMetricId: string;
    maximumMs: number | null;
    sampleCount: number;
  };
  outcomeRates: {
    completionMetricId: string;
    completionRate: number | null;
    failureMetricId: string;
    failureRate: number | null;
    terminalCount: number;
    denominatorDefinition: string;
  };
  approvalMetrics: {
    averageDecisionWaitMetricId: string;
    averageDecisionWaitMs: number | null;
    decisionCount: number;
    cancelledCount: number;
    expiredCount: number;
    pendingCount: number;
    pendingAgeMetricId: string;
    averagePendingAgeMs: number | null;
    pendingAgeSampleCount: number;
    pendingAgeDefinition: string;
  };
  stepMetrics: {
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
    hasNext: boolean;
    content: Array<{
      metricId: string;
      workflowVersionId: string;
      versionNumber: number;
      workflowStepId: string;
      stepKey: string;
      stepName: string;
      stepType: string;
      stepExecutionCount: number;
      averageLogicalElapsedMs: number | null;
      logicalElapsedSampleCount: number;
      totalAttemptProcessingMs: number | null;
      averageAttemptProcessingMs: number | null;
      attemptProcessingSampleCount: number;
      failedAttemptCount: number;
      timedOutAttemptCount: number;
      retryCount: number;
      averageApprovalDecisionWaitMs: number | null;
      approvalDecisionCount: number;
      cancelledApprovalCount: number;
      pendingApprovalCount: number;
      averagePendingApprovalAgeMs: number | null;
    }>;
  };
  executionTrends: Array<{
    metricId: string;
    bucketStart: string;
    launched: number;
    completed: number;
    failed: number;
    cancelled: number;
    active: number;
  }>;
  limitations: string[];
}

export interface WorkflowAiOptimizationRequest extends WorkflowAnalyticsParams {
  question?: string;
}

export interface WorkflowAiOptimizationResponse {
  metrics: WorkflowAnalyticsResponse;
  ai: {
    summary: string;
    bottlenecks: Array<{ observation: string; metricRefs: string[] }>;
    hypotheses: Array<{ hypothesis: string; metricRefs: string[] }>;
    recommendations: Array<{
      suggestion: string;
      metricRefs: string[];
      limitations: string[];
    }>;
    limitations: string[];
  };
}

export const WORKFLOW_AI_PROMPT_MAX_LENGTH = 20_000;

export interface WorkflowValidationIssue {
  code: string;
  path: string;
  message: string;
}

export interface WorkflowValidationResponse {
  valid: boolean;
  issues: WorkflowValidationIssue[];
}

const workflowsPath = (tenantId: string) =>
  `/tenants/${encodeURIComponent(tenantId)}/workflows`;

const workflowPath = (tenantId: string, workflowId: string) =>
  `${workflowsPath(tenantId)}/${encodeURIComponent(workflowId)}`;

const versionPath = (
  tenantId: string,
  workflowId: string,
  versionId: string,
) => `${workflowPath(tenantId, workflowId)}/versions/${encodeURIComponent(versionId)}`;

export const workflowQueryKeys = {
  tenant: (tenantId: string) => ["workflows", tenantId] as const,
  list: (tenantId: string, params: WorkflowListParams) =>
    [...workflowQueryKeys.tenant(tenantId), "list", params] as const,
  detail: (tenantId: string, workflowId: string) =>
    [...workflowQueryKeys.tenant(tenantId), workflowId] as const,
  version: (tenantId: string, workflowId: string, versionId: string) =>
    [...workflowQueryKeys.detail(tenantId, workflowId), "version", versionId] as const,
  roleCatalog: (tenantId: string) => ["tenant-roles", tenantId] as const,
};

export async function listWorkflows(
  tenantId: string,
  params: WorkflowListParams,
): Promise<PageResponse<WorkflowSummary>> {
  const response = await apiClient.get<PageResponse<WorkflowSummary>>(
    workflowsPath(tenantId),
    {
      params: {
        ...params,
        search: params.search || undefined,
        status: params.status || undefined,
      },
    },
  );
  return response.data;
}

export async function createWorkflow(
  tenantId: string,
  request: WorkflowCreateRequest,
): Promise<WorkflowSummary> {
  const response = await apiClient.post<WorkflowSummary>(
    workflowsPath(tenantId),
    request,
  );
  return response.data;
}

export async function getWorkflow(
  tenantId: string,
  workflowId: string,
): Promise<WorkflowDetail> {
  const response = await apiClient.get<WorkflowDetail>(
    workflowPath(tenantId, workflowId),
  );
  return response.data;
}

export async function updateWorkflow(
  tenantId: string,
  workflowId: string,
  request: WorkflowMetadataRequest,
): Promise<WorkflowSummary> {
  const response = await apiClient.put<WorkflowSummary>(
    workflowPath(tenantId, workflowId),
    request,
  );
  return response.data;
}

export async function createWorkflowVersion(
  tenantId: string,
  workflowId: string,
  sourceVersionId?: string,
): Promise<WorkflowVersionDetail> {
  const response = await apiClient.post<WorkflowVersionDetail>(
    `${workflowPath(tenantId, workflowId)}/versions`,
    sourceVersionId ? { sourceVersionId } : {},
  );
  return response.data;
}

export async function generateWorkflowDraft(
  tenantId: string,
  workflowId: string,
  request: WorkflowAiGenerationRequest,
): Promise<WorkflowAiGenerationResponse> {
  const response = await apiClient.post<WorkflowAiGenerationResponse>(
    `${workflowPath(tenantId, workflowId)}/ai-drafts`,
    request,
  );
  return response.data;
}

export async function askWorkflowAiAssistant(
  tenantId: string,
  workflowId: string,
  request: WorkflowAiAssistantRequest,
): Promise<WorkflowAiAssistantResponse> {
  const response = await apiClient.post<WorkflowAiAssistantResponse>(
    `${workflowPath(tenantId, workflowId)}/ai-assistant/messages`,
    request,
  );
  return response.data;
}

export async function getWorkflowAnalytics(
  tenantId: string,
  workflowId: string,
  params: WorkflowAnalyticsParams,
): Promise<WorkflowAnalyticsResponse> {
  const response = await apiClient.get<WorkflowAnalyticsResponse>(
    `${workflowPath(tenantId, workflowId)}/analytics`,
    { params },
  );
  return response.data;
}

export async function optimizeWorkflow(
  tenantId: string,
  workflowId: string,
  request: WorkflowAiOptimizationRequest,
): Promise<WorkflowAiOptimizationResponse> {
  const response = await apiClient.post<WorkflowAiOptimizationResponse>(
    `${workflowPath(tenantId, workflowId)}/ai-optimization`,
    request,
  );
  return response.data;
}

export async function getTenantRoleCodes(tenantId: string): Promise<string[]> {
  const response = await apiClient.get<Array<{ code: string }>>(
    `/tenants/${encodeURIComponent(tenantId)}/roles`,
  );
  return response.data.map((role) => role.code);
}

export async function getWorkflowVersion(
  tenantId: string,
  workflowId: string,
  versionId: string,
): Promise<WorkflowVersionDetail> {
  const response = await apiClient.get<WorkflowVersionDetail>(
    versionPath(tenantId, workflowId, versionId),
  );
  return response.data;
}

export async function updateWorkflowVersionDefinition(
  tenantId: string,
  workflowId: string,
  versionId: string,
  request: WorkflowDefinitionUpdateRequest,
): Promise<WorkflowVersionDetail> {
  const response = await apiClient.put<WorkflowVersionDetail>(
    `${versionPath(tenantId, workflowId, versionId)}/definition`,
    request,
  );
  return response.data;
}

export async function validateWorkflowVersion(
  tenantId: string,
  workflowId: string,
  versionId: string,
): Promise<WorkflowValidationResponse> {
  const response = await apiClient.post<WorkflowValidationResponse>(
    `${versionPath(tenantId, workflowId, versionId)}/validation`,
  );
  return response.data;
}

export async function publishWorkflowVersion(
  tenantId: string,
  workflowId: string,
  versionId: string,
): Promise<WorkflowVersionDetail> {
  const response = await apiClient.post<WorkflowVersionDetail>(
    `${versionPath(tenantId, workflowId, versionId)}/publish`,
  );
  return response.data;
}

export async function retireWorkflowVersion(
  tenantId: string,
  workflowId: string,
  versionId: string,
): Promise<WorkflowVersionDetail> {
  const response = await apiClient.post<WorkflowVersionDetail>(
    `${versionPath(tenantId, workflowId, versionId)}/retire`,
  );
  return response.data;
}

export async function activateWorkflow(
  tenantId: string,
  workflowId: string,
): Promise<WorkflowSummary> {
  const response = await apiClient.post<WorkflowSummary>(
    `${workflowPath(tenantId, workflowId)}/activate`,
  );
  return response.data;
}
