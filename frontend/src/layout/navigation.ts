import {
  Activity,
  BadgeCheck,
  Blocks,
  LayoutDashboard,
  Settings,
  Users,
  Workflow,
  type LucideIcon,
} from "lucide-react";

export interface NavigationItem {
  label: string;
  to: string;
  icon: LucideIcon;
}

export const navigationItems: NavigationItem[] = [
  { label: "Dashboard", to: "/", icon: LayoutDashboard },
  { label: "Workflows", to: "/workflows", icon: Workflow },
  { label: "Workflow designer", to: "/workflow-designer", icon: Blocks },
  { label: "Executions", to: "/executions", icon: Activity },
  { label: "Approvals", to: "/approvals", icon: BadgeCheck },
  { label: "Employees", to: "/employees", icon: Users },
  { label: "Settings", to: "/settings", icon: Settings },
];
