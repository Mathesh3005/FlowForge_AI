import { X } from "lucide-react";
import { NavLink, useLocation } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { navigationItems } from "./navigation";

interface SidebarProps {
  mobileOpen: boolean;
  onNavigate: () => void;
  onClose: () => void;
}

function NavigationLinks({
  onNavigate,
  tenantSearch,
  permissions,
}: Pick<SidebarProps, "onNavigate"> & {
  tenantSearch: string;
  permissions: string[];
}) {
  return (
    <nav aria-label="Main navigation" className="space-y-1 px-3">
      {navigationItems
        .filter(({ permission }) => !permission || permissions.includes(permission))
        .map(({ label, to, icon: Icon }) => (
        <NavLink
          className={({ isActive }) =>
            `flex min-h-10 items-center gap-3 rounded-control px-3 text-sm font-medium transition-colors ${
              isActive
                ? "bg-brand-50 text-brand-700"
                : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
            }`
          }
          end={to === "/"}
          key={to}
          onClick={onNavigate}
          to={`${to}${tenantSearch}`}
        >
          <Icon aria-hidden="true" size={18} strokeWidth={1.8} />
          <span>{label}</span>
        </NavLink>
        ))}
    </nav>
  );
}

export function Sidebar({ mobileOpen, onNavigate, onClose }: SidebarProps) {
  const { currentUser } = useAuth();
  const location = useLocation();
  const activeMemberships = (currentUser?.memberships ?? []).filter(
    (membership) => membership.status === "ACTIVE",
  );
  const requestedTenantId = new URLSearchParams(location.search).get("tenantId");
  const selectedMembership = requestedTenantId
    ? activeMemberships.find((membership) => membership.tenantId === requestedTenantId)
    : activeMemberships[0];
  const tenantId = selectedMembership?.tenantId ?? requestedTenantId;
  const tenantSearch = tenantId ? `?tenantId=${encodeURIComponent(tenantId)}` : "";
  const permissions = selectedMembership?.permissions ?? [];

  return (
    <>
      {mobileOpen && (
        <button
          aria-label="Close navigation"
          className="fixed inset-0 z-30 bg-slate-950/40 md:hidden"
          onClick={onClose}
          type="button"
        />
      )}
      <aside
        className={`fixed inset-y-0 left-0 z-40 flex w-64 flex-col border-r border-slate-200 bg-white transition-transform duration-200 md:translate-x-0 ${
          mobileOpen ? "translate-x-0" : "-translate-x-full"
        }`}
      >
        <div className="flex h-16 items-center justify-between border-b border-slate-200 px-5">
          <NavLink
            aria-label="FlowForge AI home"
            className="flex items-center gap-2.5"
            onClick={onNavigate}
            to={`/${tenantSearch}`}
          >
            <span className="grid size-8 place-items-center rounded-lg bg-brand-600 text-sm font-bold text-white">
              F
            </span>
            <span className="text-sm font-semibold tracking-tight text-slate-900">
              FlowForge <span className="text-brand-600">AI</span>
            </span>
          </NavLink>
          <button
            aria-label="Close navigation"
            className="rounded p-1.5 text-slate-500 hover:bg-slate-100 md:hidden"
            onClick={onClose}
            type="button"
          >
            <X aria-hidden="true" size={18} />
          </button>
        </div>
        <div className="flex-1 overflow-y-auto py-5">
          <p className="mb-2 px-6 text-[11px] font-semibold uppercase tracking-[0.12em] text-slate-400">
            Workspace
          </p>
          <NavigationLinks
            onNavigate={onNavigate}
            permissions={permissions}
            tenantSearch={tenantSearch}
          />
        </div>
        <div className="border-t border-slate-200 px-5 py-4">
          <p className="text-xs font-medium text-slate-500">Workflow automation</p>
          <p className="mt-1 text-xs text-slate-400">FlowForge AI</p>
        </div>
      </aside>
    </>
  );
}
