import { useCallback, useState } from "react";
import { Outlet } from "react-router-dom";
import { Header } from "./Header";
import { Sidebar } from "./Sidebar";

export function AppLayout() {
  const [mobileOpen, setMobileOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const closeMobileNavigation = useCallback(() => setMobileOpen(false), []);
  const openMobileNavigation = useCallback(() => setMobileOpen(true), []);
  const toggleSidebar = useCallback(
    () => setSidebarCollapsed((collapsed) => !collapsed),
    [],
  );

  return (
    <div className="min-h-screen bg-canvas text-text-primary">
      <Sidebar
        collapsed={sidebarCollapsed}
        mobileOpen={mobileOpen}
        onClose={closeMobileNavigation}
        onNavigate={closeMobileNavigation}
        onToggleCollapse={toggleSidebar}
      />
      <div
        className={`min-h-screen transition-[padding] duration-200 ${
          sidebarCollapsed ? "md:pl-[4.75rem]" : "md:pl-72"
        }`}
      >
        <Header
          mobileOpen={mobileOpen}
          onMenuClick={openMobileNavigation}
        />
        <main className="mx-auto w-full max-w-[1440px] px-4 py-6 md:px-8 md:py-8">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
