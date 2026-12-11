import { useEffect } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import type { PropsWithChildren } from "react";
import { apiClient } from "../lib/api-client";
import { getCurrentUser, isUnauthorized } from "../lib/auth-api";
import { AuthContext, authQueryKey } from "./auth-context";
import { clearSessionCache } from "./session-cache";

export function AuthProvider({ children }: PropsWithChildren) {
  const queryClient = useQueryClient();
  const currentUserQuery = useQuery({
    queryKey: authQueryKey,
    queryFn: getCurrentUser,
    retry: false,
    staleTime: 5 * 60 * 1000,
  });

  useEffect(() => {
    const interceptorId = apiClient.interceptors.response.use(
      (response) => response,
      (error: unknown) => {
        if (isUnauthorized(error)) {
          clearSessionCache(queryClient);
        }
        return Promise.reject(error);
      },
    );
    return () => apiClient.interceptors.response.eject(interceptorId);
  }, [queryClient]);

  const status = currentUserQuery.isPending
    ? "loading"
    : currentUserQuery.isError
      ? "error"
      : currentUserQuery.data
        ? "authenticated"
        : "unauthenticated";

  return (
    <AuthContext.Provider
      value={{
        currentUser: currentUserQuery.data ?? null,
        status,
        retry: () => void currentUserQuery.refetch(),
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}
