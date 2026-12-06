import { apiClient } from "./api-client";
import type {
  ApprovalTaskSummary,
  PageResponse,
} from "./dashboard-api";

export type ApprovalDecisionAction = "approve" | "reject";
export type ApprovalDecisionType = "APPROVED" | "REJECTED";

export interface ApprovalDecisionSummary {
  id: string;
  approvalTaskId: string;
  decidedByMembershipId: string;
  decision: ApprovalDecisionType;
  comment: string | null;
  decidedAt: string;
}

export const approvalQueryKeys = {
  tenant: (tenantId: string) => ["approvals", tenantId] as const,
  inbox: (tenantId: string, page: number, size: number) =>
    ["approvals", tenantId, "inbox", page, size] as const,
  task: (tenantId: string, taskId: string) =>
    ["approvals", tenantId, "task", taskId] as const,
  decisions: (tenantId: string, taskId: string) =>
    ["approvals", tenantId, "decisions", taskId] as const,
};

function tenantApprovalPath(tenantId: string) {
  return `/tenants/${encodeURIComponent(tenantId)}/approval-tasks`;
}

export async function listPendingApprovals(
  tenantId: string,
  page: number,
  size: number,
): Promise<PageResponse<ApprovalTaskSummary>> {
  const response = await apiClient.get<PageResponse<ApprovalTaskSummary>>(
    tenantApprovalPath(tenantId),
    { params: { page, size } },
  );
  return response.data;
}

export async function getApprovalTask(
  tenantId: string,
  taskId: string,
): Promise<ApprovalTaskSummary> {
  const response = await apiClient.get<ApprovalTaskSummary>(
    `${tenantApprovalPath(tenantId)}/${encodeURIComponent(taskId)}`,
  );
  return response.data;
}

export async function getApprovalDecisions(
  tenantId: string,
  taskId: string,
): Promise<ApprovalDecisionSummary[]> {
  const response = await apiClient.get<ApprovalDecisionSummary[]>(
    `${tenantApprovalPath(tenantId)}/${encodeURIComponent(taskId)}/decisions`,
  );
  return response.data;
}

export async function decideApprovalTask(
  tenantId: string,
  taskId: string,
  action: ApprovalDecisionAction,
  comment: string | null,
): Promise<ApprovalTaskSummary> {
  const response = await apiClient.post<ApprovalTaskSummary>(
    `${tenantApprovalPath(tenantId)}/${encodeURIComponent(taskId)}/${action}`,
    { comment },
  );
  return response.data;
}
