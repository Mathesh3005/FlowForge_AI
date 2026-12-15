import { apiClient } from "./api-client";
import type { PageResponse } from "./workflow-api";

export type EmploymentStatus = "ACTIVE" | "INACTIVE" | "ON_LEAVE";
export type EmployeeSortField =
  | "employeeNumber"
  | "department"
  | "jobTitle"
  | "employmentStatus"
  | "startDate"
  | "createdAt";
export type SortDirection = "asc" | "desc";

export interface EmployeeRecord {
  id: string;
  tenantId: string;
  membershipId: string;
  employeeNumber: string;
  department: string | null;
  jobTitle: string | null;
  managerEmployeeId: string | null;
  employmentStatus: EmploymentStatus;
  startDate: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface EmployeeListParams {
  page: number;
  size: number;
  search?: string;
  department?: string;
  status?: EmploymentStatus;
  sort: EmployeeSortField;
  direction: SortDirection;
}

export interface EmployeeCreateRequest {
  membershipId: string;
  employeeNumber: string;
  department: string | null;
  jobTitle: string | null;
  managerEmployeeId: string | null;
  startDate: string | null;
}

export type EmployeeUpdateRequest = Omit<EmployeeCreateRequest, "membershipId">;

export const employeeQueryKeys = {
  tenant: (tenantId: string) => ["employees", tenantId] as const,
  list: (tenantId: string, params: EmployeeListParams) =>
    [...employeeQueryKeys.tenant(tenantId), "list", params] as const,
};

function tenantEmployeePath(tenantId: string) {
  return `/tenants/${encodeURIComponent(tenantId)}/employees`;
}

export async function listEmployees(
  tenantId: string,
  params: EmployeeListParams,
): Promise<PageResponse<EmployeeRecord>> {
  const response = await apiClient.get<PageResponse<EmployeeRecord>>(
    tenantEmployeePath(tenantId),
    {
      params: {
        ...params,
        search: params.search || undefined,
        department: params.department || undefined,
        status: params.status || undefined,
      },
    },
  );
  return response.data;
}

export async function createEmployee(
  tenantId: string,
  request: EmployeeCreateRequest,
): Promise<EmployeeRecord> {
  const response = await apiClient.post<EmployeeRecord>(
    tenantEmployeePath(tenantId),
    request,
  );
  return response.data;
}

export async function updateEmployee(
  tenantId: string,
  employeeId: string,
  request: EmployeeUpdateRequest,
): Promise<EmployeeRecord> {
  const response = await apiClient.put<EmployeeRecord>(
    `${tenantEmployeePath(tenantId)}/${encodeURIComponent(employeeId)}`,
    request,
  );
  return response.data;
}

export async function updateEmployeeStatus(
  tenantId: string,
  employeeId: string,
  status: EmploymentStatus,
): Promise<EmployeeRecord> {
  const response = await apiClient.patch<EmployeeRecord>(
    `${tenantEmployeePath(tenantId)}/${encodeURIComponent(employeeId)}/status`,
    { status },
  );
  return response.data;
}
