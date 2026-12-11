import type { QueryClient } from "@tanstack/react-query";
import { clearCsrfToken } from "../lib/api-client";
import { authQueryKey } from "./auth-context";

let sessionGeneration = 0;

export function getSessionGeneration() {
  return sessionGeneration;
}

export function isSessionGenerationCurrent(generation: number) {
  return generation === sessionGeneration;
}

export function clearSessionCache(queryClient: QueryClient) {
  sessionGeneration += 1;
  queryClient.removeQueries({
    predicate: (query) => query.queryKey[0] !== "auth",
  });
  queryClient.getMutationCache().clear();
  queryClient.setQueryData(authQueryKey, null);
  clearCsrfToken();
}
