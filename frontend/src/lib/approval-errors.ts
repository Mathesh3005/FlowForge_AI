import { getApiErrorResponse } from "./api-errors";

export function getApprovalFieldError(
  error: unknown,
  field: string,
): string | undefined {
  const response = getApiErrorResponse(error);
  if (response?.status !== 400) return undefined;
  return response.fieldErrors.find((fieldError) => fieldError.field === field)
    ?.message;
}

export function getApprovalErrorMessage(
  error: unknown,
  fallback: string,
): string {
  const response = getApiErrorResponse(error);
  if (!response) return fallback;
  if (response.status === 401) {
    return "Your session has expired. Sign in again to continue.";
  }
  if (response.status === 403) {
    return "Your membership is not authorized for this task or is not assigned to it.";
  }
  if (response.status === 404) {
    return "This approval task is unavailable in the selected workspace.";
  }
  if (response.status === 409) {
    return "This approval task is no longer pending. It may have been decided, cancelled, or expired.";
  }
  if (response.status === 400) {
    return "The decision request was invalid. Review the comment and try again.";
  }
  if (response.status >= 500) {
    return "The approval service is temporarily unavailable. Try again shortly.";
  }
  return fallback;
}
