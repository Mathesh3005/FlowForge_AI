import { PanelLeftClose, PanelLeftOpen, X } from "lucide-react";
import { useEffect, useRef } from "react";
import { NavLink, useLocation } from "react-router-dom";
import { useAuth } from "../app/auth-context";
import { navigationItems } from "./navigation";

interface SidebarProps {
  collapsed?: boolean;
  mobileOpen: boolean;
  onNavigate: () => void;
  onClose: () => void;
  onToggleCollapse?: () => void;
}

function NavigationLinks({
  collapsed,
  onNavigate,
  tenantSearch,
  permissions,
}: Pick<SidebarProps, "collapsed" | "onNavigate"> & {
  tenantSearch: string;
  permissions: string[];
}) {
  return (
    <nav
      aria-label="Main navigation"
      className={`space-y-1 ${collapsed ? "px-3 md:px-2" : "px-3"}`}
    >
      {navigationItems
        .filter(({ permission }) => !permission || permissions.includes(permission))
        .map(({ label, to, icon: Icon }) => (
          <NavLink
            aria-label={collapsed ? label : undefined}
            className={({ isActive }) =>
              `group relative flex min-h-10 items-center rounded-control text-sm font-medium transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:ring-offset-2 focus-visible:ring-offset-surface ${
                collapsed
                  ? "gap-3 px-3 md:justify-center md:gap-0 md:px-0"
                  : "gap-3 px-3"
              } ${
                isActive
                  ? "bg-brand-50 text-brand-700 before:absolute before:bottom-2 before:left-0 before:top-2 before:w-0.5 before:rounded-full before:bg-brand-500"
                  : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
              }`
            }
            end={to === "/"}
            key={to}
            onClick={onNavigate}
            to={`${to}${tenantSearch}`}
          >
            <Icon aria-hidden="true" size={18} strokeWidth={1.8} />
            <span className={collapsed ? "md:sr-only" : ""}>{label}</span>
            {collapsed && (
              <span
                aria-hidden="true"
                className="pointer-events-none absolute left-full z-50 ml-3 hidden whitespace-nowrap rounded-control border border-border-subtle bg-surface-raised px-2.5 py-1.5 text-xs font-medium text-text-primary opacity-0 shadow-popover transition-opacity group-hover:opacity-100 group-focus-visible:opacity-100 md:block"
              >
                {label}
              </span>
            )}
          </NavLink>
        ))}
    </nav>
  );
}

export function Sidebar({
  collapsed = false,
  mobileOpen,
  onNavigate,
  onClose,
  onToggleCollapse,
}: SidebarProps) {
  const { currentUser } = useAuth();
  const location = useLocation();
  const sidebarRef = useRef<HTMLElement>(null);
  const previousFocusRef = useRef<HTMLElement | null>(null);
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

  useEffect(() => {
    if (!mobileOpen) {
      previousFocusRef.current?.focus();
      previousFocusRef.current = null;
      return;
    }

    previousFocusRef.current =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    const sidebar = sidebarRef.current;
    const focusableElements = () =>
      Array.from(
        sidebar?.querySelectorAll<HTMLElement>(
          'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])',
        ) ?? [],
      ).filter(
        (element) =>
          !element.classList.contains("hidden") &&
          window.getComputedStyle(element).display !== "none",
      );
    focusableElements()[0]?.focus();

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
        return;
      }
      if (
        event.key !== "Tab" ||
        window.matchMedia("(min-width: 768px)").matches
      ) {
        return;
      }

      const elements = focusableElements();
      if (elements.length === 0) return;
      const first = elements[0];
      const last = elements[elements.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    }

    document.addEventListener("keydown", handleKeyDown);
    return () => document.removeEventListener("keydown", handleKeyDown);
  }, [mobileOpen, onClose]);

  return (
    <>
      {mobileOpen && (
        <button
          aria-label="Close navigation"
          className="fixed inset-0 z-30 bg-slate-950/60 backdrop-blur-[2px] md:hidden"
          onClick={onClose}
          type="button"
        />
      )}
      <aside
        aria-label="Workspace navigation"
        className={`fixed inset-y-0 left-0 z-40 flex w-72 flex-col border-r border-border-subtle bg-surface transition-[width,transform,visibility] duration-200 ${
          collapsed ? "md:w-[4.75rem]" : "md:w-72"
        } ${
          mobileOpen
            ? "visible translate-x-0"
            : "invisible -translate-x-full md:visible md:translate-x-0"
        }`}
        id="app-navigation"
        ref={sidebarRef}
      >
        <div
          className={`flex h-16 shrink-0 items-center border-b border-border-subtle ${
            collapsed
              ? "justify-between px-5 md:justify-center md:px-2"
              : "justify-between px-5"
          }`}
        >
          <NavLink
            aria-label="FlowForge AI home"
            className={`flex min-w-0 items-center ${
              collapsed ? "gap-2.5 md:justify-center md:gap-0" : "gap-2.5"
            }`}
            onClick={onNavigate}
            to={`/${tenantSearch}`}
          >
            <span className="grid size-9 shrink-0 place-items-center rounded-control bg-brand-600 text-sm font-bold text-white shadow-sm">
              <span aria-hidden="true">F</span>
            </span>
            <span
              className={`ml-2 truncate text-sm font-semibold tracking-tight text-text-primary ${
                collapsed ? "md:sr-only" : ""
              }`}
            >
              FlowForge <span className="text-brand-600">AI</span>
            </span>
          </NavLink>
          {onToggleCollapse && (
            <button
              aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
              aria-controls="app-navigation"
              aria-expanded={!collapsed}
              className="hidden size-9 shrink-0 place-items-center rounded-control text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 md:inline-grid"
              onClick={onToggleCollapse}
              title={collapsed ? "Expand sidebar" : "Collapse sidebar"}
              type="button"
            >
              {collapsed ? (
                <PanelLeftOpen aria-hidden="true" size={17} />
              ) : (
                <PanelLeftClose aria-hidden="true" size={17} />
              )}
            </button>
          )}
          <button
            aria-label="Close navigation"
            className="grid size-9 shrink-0 place-items-center rounded-control text-text-secondary transition-colors hover:bg-surface-hover hover:text-text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 md:hidden"
            onClick={onClose}
            type="button"
          >
            <X aria-hidden="true" size={18} />
          </button>
        </div>
        <div className="flex-1 overflow-y-auto py-5">
          <p
            className={`mb-2 text-[10px] font-semibold uppercase tracking-[0.14em] text-text-secondary ${
              collapsed ? "px-6 md:px-3 md:text-center md:sr-only" : "px-6"
            }`}
          >
            {collapsed ? (
              <>
                <span className="md:hidden">Workspace</span>
                <span className="hidden md:inline">W</span>
              </>
            ) : (
              "Workspace"
            )}
          </p>
          <NavigationLinks
            collapsed={collapsed}
            onNavigate={onNavigate}
            permissions={permissions}
            tenantSearch={tenantSearch}
          />
        </div>
        <div
          className={`border-t border-border-subtle py-4 ${
            collapsed ? "px-2 text-center" : "px-5"
          }`}
        >
          <p className="text-xs font-medium text-text-secondary">
            {collapsed ? (
              <>
                <span className="md:hidden">Workflow automation</span>
                <span
                  aria-label="Workflow automation"
                  className="hidden md:inline"
                  title="Workflow automation"
                >
                  FF
                </span>
              </>
            ) : (
              "Workflow automation"
            )}
          </p>
          {!collapsed && (
            <p className="mt-1 text-xs text-text-secondary">FlowForge AI</p>
          )}
        </div>
      </aside>
    </>
  );
}
