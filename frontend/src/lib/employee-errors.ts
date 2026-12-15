import { getApiErrorResponse } from "./api-errors";

export function getEmployeeFieldError(
  error: unknown,
  field: string,
): string | undefined {
  const response = getApiErrorResponse(error);
  if (response?.status !== 400) return undefined;
  return response.fieldErrors.find((fieldError) => fieldError.field === field)
    ?.message;
}

export function getEmployeeErrorMessage(
  error: unknown,
  fallback: string,
): string {
  const response = getApiErrorResponse(error);
  if (!response) return fallback;
  if (response.status === 401) {
    return "Your session has expired. Sign in again to continue.";
  }
  if (response.status === 403) {
    return "Your workspace membership does not have permission for this action.";
  }
  if (response.status === 404) {
    return "This employee or membership is unavailable in the selected workspace.";
  }
  if (response.status === 409) {
    return "An employee with these details already exists or the record changed. Review it and try again.";
  }
  if (response.status === 400) {
    return "Review the employee details and correct any highlighted fields.";
  }
  if (response.status >= 500) {
    return "The employee service is temporarily unavailable. Try again shortly.";
  }
  return fallback;
}
