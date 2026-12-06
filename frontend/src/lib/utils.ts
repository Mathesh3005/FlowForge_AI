import { getAuthErrorMessage } from "./api-errors";

export function getErrorMessage(error: unknown, fallback: string): string {
  return getAuthErrorMessage(error, fallback);
}
