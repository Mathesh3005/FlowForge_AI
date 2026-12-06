import { useState } from "react";
import { Outlet, useLocation } from "react-router-dom";
import { Header } from "./Header";
import { Sidebar } from "./Sidebar";
import { navigationItems } from "./navigation";

export function AppLayout() {
  const [mobileOpen, setMobileOpen] = useState(false);
  const location = useLocation();
  const activeItem = navigationItems.find(
    (item) =>
      item.to === location.pathname ||
      (item.to !== "/" && location.pathname.startsWith(`${item.to}/`)),
  );

  return (
    <div className="min-h-screen bg-slate-50">
      <Sidebar
        mobileOpen={mobileOpen}
        onClose={() => setMobileOpen(false)}
        onNavigate={() => setMobileOpen(false)}
      />
      <div className="min-h-screen md:pl-64">
        <Header onMenuClick={() => setMobileOpen(true)} />
        <main className="mx-auto w-full max-w-[1440px] px-4 py-6 md:px-8 md:py-8">
          <div className="mb-6">
            <p className="text-xs font-medium uppercase tracking-wide text-slate-500">
              Workspace
            </p>
            <h1 className="mt-1 text-2xl font-semibold tracking-tight text-slate-900">
              {activeItem?.label ?? "Dashboard"}
            </h1>
          </div>
          <Outlet />
        </main>
      </div>
    </div>
  );
}
