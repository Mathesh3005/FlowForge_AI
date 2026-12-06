import { apiClient } from "./api-client";
import type { PageResponse, WorkflowSummary } from "./workflow-api";
export type {
  PageResponse,
  WorkflowStatus,
  WorkflowSummary,
} from "./workflow-api";

export type ExecutionStatus =
  | "PENDING"
  | "RUNNING"
  | "WAITING_FOR_APPROVAL"
  | "COMPLETED"
  | "FAILED"
  | "CANCELLED";

export interface WorkflowInstanceSummary {
  id: string;
  tenantId: string;
  workflowId: string;
  workflowVersionId: string;
  requestedByMembershipId: string;
  status: ExecutionStatus;
  startedAt: string | null;
  completedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ApprovalTaskSummary {
  id: string;
  tenantId: string;
  workflowInstanceId: string;
  stepExecutionId: string;
  workflowDefinitionId: string;
  workflowVersionId: string;
  requestedByMembershipId: string;
  assignedToMembershipId: string | null;
  assignedRoleCode: string | null;
  status: ApprovalTaskStatus;
  dueAt: string | null;
  createdAt: string;
  decidedAt: string | null;
}

export type ApprovalTaskStatus =
  | "PENDING"
  | "APPROVED"
  | "REJECTED"
  | "CANCELLED"
  | "EXPIRED";

export interface DashboardWorkflowData {
  total: number;
  published: number;
  recent: WorkflowSummary[];
}

export interface ExecutionStatusCount {
  status: ExecutionStatus;
  count: number;
}

export interface DashboardExecutionData {
  recent: WorkflowInstanceSummary[];
  statusCounts: ExecutionStatusCount[];
}

export const executionStatuses: ExecutionStatus[] = [
  "PENDING",
  "RUNNING",
  "WAITING_FOR_APPROVAL",
  "COMPLETED",
  "FAILED",
  "CANCELLED",
];

function tenantPath(tenantId: string, suffix: string) {
  return `/tenants/${encodeURIComponent(tenantId)}/${suffix}`;
}

export async function getDashboardWorkflows(
  tenantId: string,
): Promise<DashboardWorkflowData> {
  const path = tenantPath(tenantId, "workflows");
  const [allWorkflows, publishedWorkflows] = await Promise.all([
    apiClient.get<PageResponse<WorkflowSummary>>(path, {
      params: { page: 0, size: 5, sort: "updatedAt", direction: "desc" },
    }),
    apiClient.get<PageResponse<WorkflowSummary>>(path, {
      params: { page: 0, size: 1, status: "PUBLISHED" },
    }),
  ]);

  return {
    total: allWorkflows.data.totalElements,
    published: publishedWorkflows.data.totalElements,
    recent: allWorkflows.data.content,
  };
}

export async function getDashboardExecutions(
  tenantId: string,
): Promise<DashboardExecutionData> {
  const path = tenantPath(tenantId, "workflow-instances");
  const [recentInstances, statusCounts] = await Promise.all([
    apiClient.get<PageResponse<WorkflowInstanceSummary>>(path, {
      params: { page: 0, size: 5 },
    }),
    Promise.all(
      executionStatuses.map(async (status) => {
        const response = await apiClient.get<
          PageResponse<WorkflowInstanceSummary>
        >(path, {
          params: { page: 0, size: 1, status },
        });
        return { status, count: response.data.totalElements };
      }),
    ),
  ]);

  return {
    recent: recentInstances.data.content,
    statusCounts,
  };
}

export async function getPendingApprovalCount(
  tenantId: string,
): Promise<number> {
  const response = await apiClient.get<PageResponse<ApprovalTaskSummary>>(
    tenantPath(tenantId, "approval-tasks"),
    { params: { page: 0, size: 1 } },
  );
  return response.data.totalElements;
}
