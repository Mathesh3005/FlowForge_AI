import axios from "axios";
import { apiClient, clearCsrfToken } from "./api-client";

export interface MembershipSummary {
  tenantId: string;
  tenantName: string;
  membershipId: string;
  status: string;
  roles: string[];
  permissions: string[];
}

export interface CurrentUser {
  id: string;
  displayName: string;
  email: string;
  memberships: MembershipSummary[];
}

export interface LoginCredentials {
  email: string;
  password: string;
}

export interface RegistrationRequest {
  displayName: string;
  email: string;
  password: string;
}

export interface RegistrationResponse {
  userId: string;
  email: string;
  status: string;
}

export function isUnauthorized(error: unknown): boolean {
  return axios.isAxiosError(error) && error.response?.status === 401;
}

export async function getCurrentUser(): Promise<CurrentUser | null> {
  try {
    const response = await apiClient.get<CurrentUser>("/auth/me");
    return response.data;
  } catch (error) {
    if (isUnauthorized(error)) {
      return null;
    }
    throw error;
  }
}

export async function login(credentials: LoginCredentials): Promise<CurrentUser> {
  const response = await apiClient.post<CurrentUser>("/auth/login", credentials);
  clearCsrfToken();
  return response.data;
}

export async function register(
  request: RegistrationRequest,
): Promise<RegistrationResponse> {
  const response = await apiClient.post<RegistrationResponse>(
    "/auth/register",
    request,
  );
  return response.data;
}

export async function verifyEmail(token: string): Promise<void> {
  await apiClient.post("/auth/verify-email", { token });
}

export async function resendVerification(email: string): Promise<void> {
  await apiClient.post("/auth/resend-verification", { email });
}

export async function logout(): Promise<void> {
  await apiClient.post("/auth/logout");
  clearCsrfToken();
}
