import { Menu } from "lucide-react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { clearSessionCache } from "../app/session-cache";
import { Dropdown } from "../components/ui";
import { logout } from "../lib/auth-api";
import { getErrorMessage } from "../lib/utils";

interface HeaderProps {
  onMenuClick: () => void;
}

export function Header({ onMenuClick }: HeaderProps) {
  const { currentUser } = useAuth();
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

  return (
    <header className="sticky top-0 z-20 flex h-16 items-center justify-between border-b border-slate-200 bg-white/95 px-4 backdrop-blur md:px-8">
      <div className="flex items-center gap-3">
        <button
          aria-label="Open navigation"
          className="rounded-control p-2 text-slate-600 hover:bg-slate-100 md:hidden"
          onClick={onMenuClick}
          type="button"
        >
          <Menu aria-hidden="true" size={20} />
        </button>
        <p className="hidden text-sm text-slate-500 sm:block">
          Workflow operations
        </p>
      </div>
      <div className="flex items-center gap-2">
        {logoutMutation.isError && (
          <p
            className="fixed right-4 top-[4.25rem] z-50 max-w-xs rounded-control border border-red-200 bg-white px-3 py-2 text-xs text-red-600 shadow-card"
            role="alert"
          >
            {getErrorMessage(logoutMutation.error, "Unable to sign out. Try again.")}
          </p>
        )}
        <Dropdown
          label={
            <span className="flex items-center gap-2">
              <span className="grid size-8 place-items-center rounded-full bg-slate-100 text-xs font-semibold text-slate-700">
                {initials ?? "U"}
              </span>
              <span className="hidden max-w-36 truncate sm:inline">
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
