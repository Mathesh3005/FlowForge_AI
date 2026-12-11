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
  permission?: string;
}

export const navigationItems: NavigationItem[] = [
  { label: "Dashboard", to: "/", icon: LayoutDashboard },
  { label: "Workflows", to: "/workflows", icon: Workflow, permission: "WORKFLOW_READ" },
  { label: "Workflow designer", to: "/workflow-designer", icon: Blocks, permission: "WORKFLOW_READ" },
  { label: "Executions", to: "/executions", icon: Activity, permission: "WORKFLOW_RUN_READ" },
  { label: "Approvals", to: "/approvals", icon: BadgeCheck, permission: "APPROVAL_TASK_READ" },
  { label: "Employees", to: "/employees", icon: Users, permission: "EMPLOYEE_READ" },
  { label: "Settings", to: "/settings", icon: Settings },
];
