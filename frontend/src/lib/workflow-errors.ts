import { getApiErrorResponse } from "./api-errors";

export function getWorkflowFieldError(
  error: unknown,
  field: string,
): string | undefined {
  return getApiErrorResponse(error)?.fieldErrors.find(
    (fieldError) => fieldError.field === field,
  )?.message;
}

export function getWorkflowErrorMessage(
  error: unknown,
  fallback: string,
): string {
  const response = getApiErrorResponse(error);
  if (!response) return fallback;
  if (response.status === 401) {
    return "Your session has expired. Sign in again to continue.";
  }
  if (response.status === 403) {
    return "Your current workspace membership does not have permission for this action.";
  }
  if (response.status === 404) {
    return "This workflow is unavailable in the selected workspace.";
  }
  if (response.status === 409) {
    return response.detail || "The workflow changed and this action could not be completed.";
  }
  if (response.status === 400) {
    return response.detail || "Review the workflow data and try again.";
  }
  if (response.status >= 500) {
    return "The workflow service is temporarily unavailable. Try again shortly.";
  }
  return fallback;
}
