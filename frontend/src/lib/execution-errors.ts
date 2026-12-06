import { getApiErrorResponse } from "./api-errors";

export function getExecutionErrorMessage(
  error: unknown,
  fallback: string,
): string {
  const response = getApiErrorResponse(error);
  if (!response) return fallback;
  if (response.status === 401) {
    return "Your session has expired. Sign in again to continue.";
  }
  if (response.status === 403) {
    return "The request was denied by a security check. Refresh the page and verify your workspace permissions.";
  }
  if (response.status === 404) {
    return "This execution is unavailable in the selected workspace.";
  }
  if (response.status === 409) {
    return "This execution can no longer be cancelled. Refresh to see its current status.";
  }
  if (response.status === 400) {
    return "The execution request was invalid. Refresh the page and try again.";
  }
  if (response.status >= 500) {
    return "The execution service is temporarily unavailable. Try again shortly.";
  }
  return fallback;
}
