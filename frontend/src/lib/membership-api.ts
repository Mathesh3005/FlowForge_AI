import { apiClient } from "./api-client";
import type { PageResponse } from "./workflow-api";

export type MembershipStatus =
  | "INVITED"
  | "ACTIVE"
  | "SUSPENDED"
  | "REMOVED";

export interface MembershipRecord {
  id: string;
  tenantId: string;
  userId: string;
  email: string;
  displayName: string;
  status: MembershipStatus;
  joinedAt: string | null;
  roles: string[];
  createdAt: string;
  updatedAt: string;
}

export const membershipQueryKeys = {
  tenant: (tenantId: string) => ["memberships", tenantId] as const,
  list: (tenantId: string, page: number, size: number) =>
    [...membershipQueryKeys.tenant(tenantId), "list", page, size] as const,
  detail: (tenantId: string, membershipId: string) =>
    [...membershipQueryKeys.tenant(tenantId), "detail", membershipId] as const,
};

function tenantMembershipPath(tenantId: string) {
  return `/tenants/${encodeURIComponent(tenantId)}/memberships`;
}

export async function listTenantMemberships(
  tenantId: string,
  page: number,
  size: number,
): Promise<PageResponse<MembershipRecord>> {
  const response = await apiClient.get<PageResponse<MembershipRecord>>(
    tenantMembershipPath(tenantId),
    { params: { page, size } },
  );
  return response.data;
}

export async function getTenantMembership(
  tenantId: string,
  membershipId: string,
): Promise<MembershipRecord> {
  const response = await apiClient.get<MembershipRecord>(
    `${tenantMembershipPath(tenantId)}/${encodeURIComponent(membershipId)}`,
  );
  return response.data;
}
