import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ArrowRight, Workflow } from "lucide-react";
import { useState, type FormEvent } from "react";
import { Link, Navigate, useLocation, useNavigate } from "react-router-dom";
import { authQueryKey, useAuth } from "../app/auth-context";
import { Button, Input } from "../components/ui";
import { ErrorState, LoadingState } from "../components/ui/feedback";
import { getAuthErrorMessage, getAuthFieldErrors } from "../lib/api-errors";
import { login } from "../lib/auth-api";
import { validateLogin } from "../lib/auth-validation";
import { getReturnDestination } from "../lib/route-state";

export function LoginPage() {
  const { status, retry } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const queryClient = useQueryClient();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [clientErrors, setClientErrors] = useState<
    Partial<Record<"email" | "password", string>>
  >({});
  const loginMutation = useMutation({
    mutationFn: login,
    onSuccess: (currentUser) => {
      queryClient.setQueryData(authQueryKey, currentUser);
      navigate(getReturnDestination(location.state), { replace: true });
    },
  });
  const serverErrors = getAuthFieldErrors(loginMutation.error);

  if (status === "loading") {
    return <LoadingState label="Checking your session…" />;
  }

  if (status === "error") {
    return (
      <div className="grid min-h-screen place-items-center bg-slate-50 p-6">
        <ErrorState
          title="Unable to reach FlowForge AI"
          description="Check your connection before signing in."
          onRetry={retry}
        />
      </div>
    );
  }

  if (status === "authenticated") {
    return <Navigate to={getReturnDestination(location.state)} replace />;
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const errors = validateLogin(email, password);
    setClientErrors(errors);
    if (Object.keys(errors).length > 0) return;

    loginMutation.reset();
    loginMutation.mutate({ email: email.trim(), password });
  }

  return (
    <main className="grid min-h-screen bg-white md:grid-cols-[minmax(0,1fr)_minmax(22rem,0.8fr)]">
      <section className="flex items-center justify-center px-6 py-12 md:px-12">
        <div className="w-full max-w-sm">
          <div className="mb-10 flex items-center gap-2.5">
            <span className="grid size-9 place-items-center rounded-lg bg-brand-600 text-white">
              <Workflow aria-hidden="true" size={19} />
            </span>
            <span className="text-base font-semibold tracking-tight text-slate-900">
              FlowForge <span className="text-brand-600">AI</span>
            </span>
          </div>
          <h1 className="text-2xl font-semibold tracking-tight text-slate-900">
            Welcome back
          </h1>
          <p className="mt-2 text-sm text-slate-600">
            Sign in to access your workflow workspace.
          </p>
          <form className="mt-8 space-y-5" noValidate onSubmit={handleSubmit}>
            <Input
              autoComplete="email"
              error={clientErrors.email ?? serverErrors.email}
              label="Email"
              maxLength={320}
              name="email"
              onChange={(event) => {
                setEmail(event.target.value);
                setClientErrors((errors) => ({ ...errors, email: undefined }));
                loginMutation.reset();
              }}
              placeholder="name@company.com"
              required
              type="email"
              value={email}
            />
            <Input
              autoComplete="current-password"
              error={clientErrors.password ?? serverErrors.password}
              label="Password"
              name="password"
              onChange={(event) => {
                setPassword(event.target.value);
                setClientErrors((errors) => ({ ...errors, password: undefined }));
                loginMutation.reset();
              }}
              required
              type="password"
              value={password}
            />
            {loginMutation.isError && (
              <p className="text-sm text-red-600" role="alert">
                {getAuthErrorMessage(
                  loginMutation.error,
                  "Unable to sign in. Try again.",
                )}
              </p>
            )}
            <Button
              className="w-full"
              disabled={loginMutation.isPending}
              type="submit"
            >
              {loginMutation.isPending ? "Signing in…" : "Sign in"}
              {!loginMutation.isPending && (
                <ArrowRight aria-hidden="true" size={16} />
              )}
            </Button>
            <p className="text-center text-sm text-slate-600">
              Need an account?{" "}
              <Link
                className="font-medium text-brand-700 hover:text-accent-primary"
                to="/register"
              >
                Create one
              </Link>
            </p>
          </form>
        </div>
      </section>
      <aside className="hidden flex-col justify-between bg-slate-50 p-12 md:flex">
        <div className="max-w-md">
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-700">
            FlowForge AI
          </p>
          <h2 className="mt-5 text-3xl font-semibold leading-tight tracking-tight text-slate-900">
            Keep work moving with clear, controlled workflows.
          </h2>
          <p className="mt-4 text-base leading-7 text-slate-600">
            A single workspace for workflow operations, execution visibility,
            and approvals.
          </p>
        </div>
        <p className="text-xs text-slate-400">
          Session security is managed by your FlowForge workspace.
        </p>
      </aside>
    </main>
  );
}
