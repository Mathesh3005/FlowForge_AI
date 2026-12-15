import { useMutation } from "@tanstack/react-query";
import { CheckCircle2, Workflow } from "lucide-react";
import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import { Button, Input } from "../components/ui";
import {
  getAuthErrorMessage,
  getAuthFieldErrors,
} from "../lib/api-errors";
import type { RegistrationResponse } from "../lib/auth-api";
import { register } from "../lib/auth-api";
import { validateRegistration } from "../lib/auth-validation";
import type { AuthFormErrors } from "../lib/auth-validation";

export function RegistrationPage() {
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [clientErrors, setClientErrors] = useState<AuthFormErrors>({});
  const [registration, setRegistration] =
    useState<RegistrationResponse | null>(null);
  const registrationMutation = useMutation({
    mutationFn: register,
    onSuccess: setRegistration,
  });
  const serverErrors = getAuthFieldErrors(registrationMutation.error);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const errors = validateRegistration(displayName, email, password);
    setClientErrors(errors);
    if (Object.keys(errors).length > 0) return;

    registrationMutation.reset();
    registrationMutation.mutate({
      displayName: displayName.trim(),
      email: email.trim(),
      password,
    });
  }

  function clearFieldError(field: keyof AuthFormErrors) {
    setClientErrors((errors) => ({ ...errors, [field]: undefined }));
    registrationMutation.reset();
  }

  return (
    <main className="grid min-h-screen place-items-center bg-slate-50 px-4 py-10">
      <section className="w-full max-w-md rounded-panel border border-slate-200 bg-white p-6 shadow-card sm:p-8">
        <div className="mb-8 flex items-center gap-2.5">
          <span className="grid size-9 place-items-center rounded-lg bg-brand-600 text-white">
            <Workflow aria-hidden="true" size={19} />
          </span>
          <span className="text-base font-semibold tracking-tight text-slate-900">
            FlowForge <span className="text-brand-600">AI</span>
          </span>
        </div>

        {registration ? (
          <div className="text-center">
            <CheckCircle2
              aria-hidden="true"
              className="mx-auto text-emerald-600"
              size={32}
            />
            <h1 className="mt-4 text-xl font-semibold text-slate-900">
              Check your email
            </h1>
            <p className="mt-2 text-sm text-slate-600">
              We sent a verification link to {registration.email}. Verify your
              email address before signing in.
            </p>
            <Link
              className="mt-6 inline-flex min-h-10 w-full items-center justify-center rounded-control bg-brand-600 px-4 text-sm font-medium text-white shadow-sm transition-colors hover:bg-brand-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2"
              to="/login"
            >
              Go to sign in
            </Link>
          </div>
        ) : (
          <>
            <h1 className="text-xl font-semibold tracking-tight text-slate-900">
              Create an account
            </h1>
            <p className="mt-2 text-sm text-slate-600">
              Registration is available only when enabled by your FlowForge
              administrator.
            </p>

            <form className="mt-7 space-y-5" noValidate onSubmit={handleSubmit}>
              <Input
                autoComplete="name"
                error={clientErrors.displayName ?? serverErrors.displayName}
                label="Display name"
                maxLength={160}
                name="displayName"
                onChange={(event) => {
                  setDisplayName(event.target.value);
                  clearFieldError("displayName");
                }}
                required
                value={displayName}
              />
              <Input
                autoComplete="email"
                error={clientErrors.email ?? serverErrors.email}
                label="Email"
                maxLength={320}
                name="email"
                onChange={(event) => {
                  setEmail(event.target.value);
                  clearFieldError("email");
                }}
                placeholder="name@company.com"
                required
                type="email"
                value={email}
              />
              <Input
                autoComplete="new-password"
                error={clientErrors.password ?? serverErrors.password}
                hint="At least 12 characters; maximum 72 UTF-8 bytes."
                label="Password"
                name="password"
                onChange={(event) => {
                  setPassword(event.target.value);
                  clearFieldError("password");
                }}
                required
                type="password"
                value={password}
              />
              {registrationMutation.isError && (
                <p className="text-sm text-red-600" role="alert">
                  {getAuthErrorMessage(
                    registrationMutation.error,
                    "Unable to create your account. Try again.",
                  )}
                </p>
              )}
              <Button
                className="w-full"
                disabled={registrationMutation.isPending}
                type="submit"
              >
                {registrationMutation.isPending
                  ? "Creating account…"
                  : "Create account"}
              </Button>
            </form>
          </>
        )}

        <p className="mt-6 text-center text-sm text-slate-600">
          Already have an account?{" "}
          <Link
            className="font-medium text-brand-700 hover:text-accent-primary"
            to="/login"
          >
            Sign in
          </Link>
        </p>
      </section>
    </main>
  );
}
