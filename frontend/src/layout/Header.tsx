import { Building2, Menu, Moon, Sun } from "lucide-react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { clearSessionCache } from "../app/session-cache";
import { useTheme } from "../app/theme";
import { Dropdown } from "../components/ui";
import { logout } from "../lib/auth-api";
import { getErrorMessage } from "../lib/utils";

interface HeaderProps {
  mobileOpen?: boolean;
  onMenuClick: () => void;
}

export function Header({ mobileOpen = false, onMenuClick }: HeaderProps) {
  const { currentUser } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const location = useLocation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const logoutMutation = useMutation({
    mutationFn: logout,
    onSuccess: () => {
      clearSessionCache(queryClient);
      navigate("/login", { replace: true });
    },
  });

  const initials = currentUser?.displayName
    .split(" ")
    .map((part) => part[0])
    .slice(0, 2)
    .join("")
    .toUpperCase();
  const activeMemberships = (currentUser?.memberships ?? []).filter(
    (membership) => membership.status === "ACTIVE",
  );
  const requestedTenantId = new URLSearchParams(location.search).get("tenantId");
  const selectedMembership =
    requestedTenantId === null
      ? activeMemberships[0]
      : activeMemberships.find(
          (membership) => membership.tenantId === requestedTenantId,
        );

  return (
    <header className="sticky top-0 z-20 flex h-16 items-center justify-between border-b border-border-subtle bg-surface/95 px-4 backdrop-blur-xl md:px-8">
      <div className="flex min-w-0 items-center gap-3">
        <button
          aria-label="Open navigation"
          aria-controls="app-navigation"
          aria-expanded={mobileOpen}
          className="grid size-9 shrink-0 place-items-center rounded-control text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 md:hidden"
          onClick={onMenuClick}
          type="button"
        >
          <Menu aria-hidden="true" size={20} />
        </button>
        <div className="flex min-w-0 items-center gap-2.5">
          <span className="grid size-8 shrink-0 place-items-center rounded-control border border-border-subtle bg-surface-raised text-text-secondary">
            <Building2 aria-hidden="true" size={15} />
          </span>
          <div className="min-w-0">
            <p className="text-[10px] font-medium uppercase tracking-[0.12em] text-text-secondary">
              Workspace
            </p>
            <p className="max-w-[42vw] truncate text-sm font-medium text-text-primary sm:max-w-64">
              {selectedMembership?.tenantName ?? "FlowForge AI"}
            </p>
          </div>
        </div>
      </div>
      <div className="flex shrink-0 items-center gap-1 sm:gap-2">
        {logoutMutation.isError && (
          <p
            className="fixed right-4 top-[4.25rem] z-50 max-w-xs rounded-control border border-red-200 bg-surface px-3 py-2 text-xs text-red-600 shadow-card"
            role="alert"
          >
            {getErrorMessage(logoutMutation.error, "Unable to sign out. Try again.")}
          </p>
        )}
        <button
          aria-label={`Switch to ${theme === "dark" ? "light" : "dark"} theme`}
          className="inline-flex size-9 items-center justify-center gap-2 rounded-control text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 sm:w-auto sm:px-2.5"
          onClick={toggleTheme}
          title={`Switch to ${theme === "dark" ? "light" : "dark"} theme`}
          type="button"
        >
          {theme === "dark" ? (
            <Sun aria-hidden="true" size={17} />
          ) : (
            <Moon aria-hidden="true" size={17} />
          )}
          <span className="hidden text-xs font-medium sm:inline">
            {theme === "dark" ? "Light" : "Dark"}
          </span>
        </button>
        <Dropdown
          label={
            <span className="flex items-center gap-2">
              <span className="grid size-8 place-items-center rounded-full border border-border-subtle bg-surface-raised text-xs font-semibold text-text-primary">
                {initials ?? "U"}
              </span>
              <span className="hidden max-w-36 truncate text-text-secondary sm:inline">
                {currentUser?.displayName ?? "Account"}
              </span>
            </span>
          }
          items={[
            {
              label: logoutMutation.isPending ? "Signing out…" : "Sign out",
              onSelect: () => logoutMutation.mutate(),
              destructive: true,
            },
          ]}
        />
      </div>
    </header>
  );
}
