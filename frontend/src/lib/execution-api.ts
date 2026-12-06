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

export const executionQueryKeys = {
  tenant: (tenantId: string) => ["executions", tenantId] as const,
  list: (tenantId: string, params: ExecutionListParams) =>
    ["executions", tenantId, "list", params] as const,
  detail: (tenantId: string, instanceId: string) =>
    ["executions", tenantId, "detail", instanceId] as const,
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
