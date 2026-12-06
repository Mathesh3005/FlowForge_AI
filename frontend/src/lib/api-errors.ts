export interface ApiFieldError {
  field: string;
  code: string;
  message: string;
}

export interface ApiErrorResponse {
  status: number;
  code: string;
  detail: string;
  instance: string;
  correlationId: string;
  fieldErrors: ApiFieldError[];
}

export type AuthField = "displayName" | "email" | "password";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function isApiFieldError(value: unknown): value is ApiFieldError {
  return (
    isRecord(value) &&
    typeof value.field === "string" &&
    typeof value.code === "string" &&
    typeof value.message === "string"
  );
}

function isApiErrorResponse(value: unknown): value is ApiErrorResponse {
  return (
    isRecord(value) &&
    typeof value.status === "number" &&
    typeof value.code === "string" &&
    typeof value.detail === "string" &&
    typeof value.instance === "string" &&
    typeof value.correlationId === "string" &&
    Array.isArray(value.fieldErrors) &&
    value.fieldErrors.every(isApiFieldError)
  );
}

export function getApiErrorResponse(
  error: unknown,
): ApiErrorResponse | undefined {
  if (!isRecord(error) || !isRecord(error.response)) {
    return undefined;
  }
  return isApiErrorResponse(error.response.data)
    ? error.response.data
    : undefined;
}

export function getAuthErrorMessage(error: unknown, fallback: string): string {
  const response = getApiErrorResponse(error);
  if (!response) {
    return fallback;
  }

  if (response.status === 401) {
    return "The email or password is incorrect.";
  }
  if (response.status === 403 && response.code === "REGISTRATION_DISABLED") {
    return "Registration is not available.";
  }
  if (response.status === 403) {
    return "The security token was rejected. Refresh the page and try again.";
  }
  if (response.status === 409) {
    return "Unable to register with these details.";
  }
  if (response.status >= 500) {
    return "The service is temporarily unavailable. Try again later.";
  }
  if (response.status === 400 && response.detail) {
    return response.detail;
  }
  return fallback;
}

export function getAuthFieldErrors(
  error: unknown,
): Partial<Record<AuthField, string>> {
  const response = getApiErrorResponse(error);
  if (response?.status !== 400 || !Array.isArray(response.fieldErrors)) {
    return {};
  }

  const fieldErrors: Partial<Record<AuthField, string>> = {};
  for (const fieldError of response.fieldErrors) {
    if (
      (fieldError.field === "displayName" ||
        fieldError.field === "email" ||
        fieldError.field === "password") &&
      typeof fieldError.message === "string" &&
      !fieldErrors[fieldError.field]
    ) {
      fieldErrors[fieldError.field] = fieldError.message;
    }
  }
  return fieldErrors;
}
