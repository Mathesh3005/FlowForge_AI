import { Navigate, useLocation } from "react-router-dom";
import type { PropsWithChildren } from "react";
import { useAuth } from "./auth-context";
import { ErrorState } from "../components/ui/feedback";
import { LoadingState } from "../components/ui/feedback";

export function RequireAuth({ children }: PropsWithChildren) {
  const { status, retry } = useAuth();
  const location = useLocation();

  if (status === "loading") {
    return <LoadingState label="Checking your session…" />;
  }

  if (status === "error") {
    return (
      <div className="grid min-h-screen place-items-center p-6">
        <ErrorState
          title="We couldn’t verify your session"
          description="Check your connection and try again."
          onRetry={retry}
        />
      </div>
    );
  }

  if (status === "unauthenticated") {
    return <Navigate to="/login" replace state={{ from: location }} />;
  }

  return children;
}
