import { useMutation } from "@tanstack/react-query";
import { CheckCircle2, Workflow } from "lucide-react";
import type { FormEvent } from "react";
import { Link, useLocation } from "react-router-dom";
import { Button } from "../components/ui";
import { getAuthErrorMessage } from "../lib/api-errors";
import { verifyEmail } from "../lib/auth-api";

export function EmailVerificationPage() {
  const { hash } = useLocation();
  const token = new URLSearchParams(hash.slice(1)).get("token");
  const verificationMutation = useMutation({ mutationFn: verifyEmail });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (token) verificationMutation.mutate(token);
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

        {verificationMutation.isSuccess ? (
          <div className="text-center">
            <CheckCircle2
              aria-hidden="true"
              className="mx-auto text-emerald-600"
              size={32}
            />
            <h1 className="mt-4 text-xl font-semibold text-slate-900">
              Email verified
            </h1>
            <p className="mt-2 text-sm text-slate-600">
              Your account is ready. You can now sign in.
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
              Verify your email
            </h1>
            <p className="mt-2 text-sm text-slate-600">
              Confirm that you own this email address to activate your account.
            </p>
            {token ? (
              <form className="mt-7" onSubmit={handleSubmit}>
                {verificationMutation.isError && (
                  <p className="mb-4 text-sm text-red-600" role="alert">
                    {getAuthErrorMessage(
                      verificationMutation.error,
                      "This verification link is invalid or has expired.",
                    )}
                  </p>
                )}
                <Button
                  className="w-full"
                  disabled={verificationMutation.isPending}
                  type="submit"
                >
                  {verificationMutation.isPending
                    ? "Verifying…"
                    : "Verify email"}
                </Button>
              </form>
            ) : (
              <p className="mt-5 text-sm text-red-600" role="alert">
                This verification link is missing its token or has expired.
              </p>
            )}
          </>
        )}
      </section>
    </main>
  );
}
