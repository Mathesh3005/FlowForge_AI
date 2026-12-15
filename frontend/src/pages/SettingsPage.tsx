import { Building2, Moon, Sun, UserRound } from "lucide-react";
import { useAuth } from "../app/auth-context";
import { useTheme } from "../app/theme";
import { Badge, Button, EmptyState, ErrorState } from "../components/ui";

function membershipStatusTone(status: string): "green" | "amber" | "neutral" | "red" {
  if (status === "ACTIVE") return "green";
  if (status === "INVITED") return "amber";
  if (status === "SUSPENDED" || status === "REMOVED") return "red";
  return "neutral";
}

function formatStatus(status: string) {
  return status.replaceAll("_", " ").toLowerCase().replace(/^\w/, (letter) => letter.toUpperCase());
}

export function SettingsPage() {
  const { currentUser, status, retry } = useAuth();
  const { theme, toggleTheme } = useTheme();

  if (status === "loading") {
    return (
      <section aria-label="Loading settings" className="space-y-6" role="status">
        <span className="sr-only">Loading account settings…</span>
        <div aria-hidden="true" className="h-24 animate-pulse rounded-panel border border-border-subtle bg-surface" />
        <div aria-hidden="true" className="h-48 animate-pulse rounded-panel border border-border-subtle bg-surface" />
      </section>
    );
  }

  if (status === "error") {
    return (
      <ErrorState
        description="Account and workspace details could not be loaded."
        onRetry={retry}
        title="Settings unavailable"
      />
    );
  }

  if (!currentUser) {
    return (
      <ErrorState
        description="Sign in to view your account and workspace settings."
        title="Account unavailable"
      />
    );
  }

  return (
    <div className="mx-auto w-full max-w-5xl space-y-8">
      <header className="border-b border-border-subtle pb-6">
        <p className="text-sm font-medium text-accent-primary">Personalize FlowForge</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight text-text-primary">Settings</h1>
        <p className="mt-2 max-w-2xl text-sm leading-6 text-text-secondary">
          Review your account and workspace access, and choose your preferred appearance.
        </p>
      </header>

      <section aria-labelledby="account-heading" className="rounded-panel border border-border-subtle bg-surface shadow-card">
        <div className="flex items-start gap-4 border-b border-border-subtle px-5 py-5 sm:px-6">
          <span className="grid size-10 shrink-0 place-items-center rounded-control bg-accent-primary/10 text-accent-primary">
            <UserRound aria-hidden="true" size={19} />
          </span>
          <div>
            <h2 className="text-base font-semibold text-text-primary" id="account-heading">Account</h2>
            <p className="mt-1 text-sm text-text-secondary">
              Identity details associated with your signed-in account.
            </p>
          </div>
        </div>
        <dl className="grid gap-5 px-5 py-5 sm:grid-cols-2 sm:px-6">
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">Name</dt>
            <dd className="mt-1 break-words text-sm font-medium text-text-primary">
              {currentUser.displayName || "Name not provided"}
            </dd>
          </div>
          <div>
            <dt className="text-xs font-medium uppercase tracking-wide text-text-muted">Email</dt>
            <dd className="mt-1 break-all text-sm font-medium text-text-primary">{currentUser.email}</dd>
          </div>
        </dl>
        <p className="border-t border-border-subtle px-5 py-3 text-xs text-text-muted sm:px-6">
          Account details are read-only here; profile editing is not currently supported.
        </p>
      </section>

      <section aria-labelledby="appearance-heading" className="rounded-panel border border-border-subtle bg-surface shadow-card">
        <div className="flex flex-col gap-5 px-5 py-5 sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <div className="flex items-start gap-4">
            <span className="grid size-10 shrink-0 place-items-center rounded-control bg-accent-secondary/10 text-accent-secondary">
              {theme === "dark" ? <Moon aria-hidden="true" size={19} /> : <Sun aria-hidden="true" size={19} />}
            </span>
            <div>
              <h2 className="text-base font-semibold text-text-primary" id="appearance-heading">Appearance</h2>
              <p className="mt-1 text-sm text-text-secondary">
                Your preference is saved on this device and does not change account or workspace access.
              </p>
              <p className="mt-2 text-sm text-text-muted">
                Current theme: <span className="font-medium capitalize text-text-secondary">{theme}</span>
              </p>
            </div>
          </div>
          <Button
            aria-label={`Switch to ${theme === "dark" ? "light" : "dark"} theme`}
            onClick={toggleTheme}
            variant="secondary"
          >
            {theme === "dark" ? <Sun aria-hidden="true" size={16} /> : <Moon aria-hidden="true" size={16} />}
            Switch to {theme === "dark" ? "light" : "dark"} theme
          </Button>
        </div>
      </section>

      <section aria-labelledby="workspaces-heading" className="space-y-4">
        <div>
          <div className="flex items-center gap-2">
            <Building2 aria-hidden="true" className="text-text-muted" size={18} />
            <h2 className="text-lg font-semibold text-text-primary" id="workspaces-heading">
              Workspace memberships
            </h2>
          </div>
          <p className="mt-1 text-sm text-text-secondary">
            Membership status and roles currently associated with your account.
          </p>
        </div>

        {currentUser.memberships.length === 0 ? (
          <div className="rounded-panel border border-border-subtle bg-surface">
            <EmptyState
              description="Your account is not currently associated with a workspace."
              title="No workspace memberships"
            />
          </div>
        ) : (
          <ul className="grid gap-3 lg:grid-cols-2">
            {currentUser.memberships.map((membership) => (
              <li
                className="rounded-panel border border-border-subtle bg-surface p-5 shadow-card"
                key={`${membership.tenantId}-${membership.membershipId}`}
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h3 className="break-words font-medium text-text-primary">{membership.tenantName}</h3>
                    <p className="mt-1 break-all font-mono text-xs text-text-muted">
                      Workspace ID: {membership.tenantId}
                    </p>
                  </div>
                  <Badge tone={membershipStatusTone(membership.status)}>
                    {formatStatus(membership.status)}
                  </Badge>
                </div>
                <div className="mt-4">
                  <p className="text-xs font-medium uppercase tracking-wide text-text-muted">Roles</p>
                  <div className="mt-2 flex flex-wrap gap-2">
                    {membership.roles.length > 0 ? (
                      membership.roles.map((role) => (
                        <Badge className="break-all" key={role} tone="neutral">{role}</Badge>
                      ))
                    ) : (
                      <span className="text-sm text-text-secondary">No roles assigned</span>
                    )}
                  </div>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
