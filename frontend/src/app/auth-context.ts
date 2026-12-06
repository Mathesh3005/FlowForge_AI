import { createContext, useContext } from "react";
import type { CurrentUser } from "../lib/auth-api";

export const authQueryKey = ["auth", "current-user"] as const;

type AuthStatus = "loading" | "authenticated" | "unauthenticated" | "error";

interface AuthContextValue {
  currentUser: CurrentUser | null;
  status: AuthStatus;
  retry: () => void;
}

export const AuthContext = createContext<AuthContextValue | null>(null);

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used within AuthProvider");
  }
  return context;
}