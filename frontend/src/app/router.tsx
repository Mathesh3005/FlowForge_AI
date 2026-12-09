import { createBrowserRouter } from "react-router-dom";
import { RequireAuth } from "./RequireAuth";
import { AppLayout } from "../layout/AppLayout";
import { DashboardPage } from "../pages/DashboardPage";
import { EmployeesPage } from "../pages/EmployeesPage";
import { EmailVerificationPage } from "../pages/EmailVerificationPage";
import { ExecutionDetailsPage } from "../pages/ExecutionDetailsPage";
import { ExecutionsPage } from "../pages/ExecutionsPage";
import { ApprovalDetailsPage } from "../pages/ApprovalDetailsPage";
import { ApprovalsPage } from "../pages/ApprovalsPage";
import { LoginPage } from "../pages/LoginPage";
import { NotFoundPage } from "../pages/NotFoundPage";
import { RegistrationPage } from "../pages/RegistrationPage";
import { SettingsPage } from "../pages/SettingsPage";
import { WorkflowDesignerPage } from "../pages/WorkflowDesignerPage";
import { WorkflowDetailsPage } from "../pages/WorkflowDetailsPage";
import { WorkflowCanvasPage } from "../pages/WorkflowCanvasPage";
import { WorkflowsPage } from "../pages/WorkflowsPage";

export const router = createBrowserRouter([
  {
    path: "/login",
    element: <LoginPage />,
  },
  {
    path: "/register",
    element: <RegistrationPage />,
  },
  {
    path: "/verify-email",
    element: <EmailVerificationPage />,
  },
  {
    path: "/",
    element: (
      <RequireAuth>
        <AppLayout />
      </RequireAuth>
    ),
    children: [
      { index: true, element: <DashboardPage /> },
      { path: "workflows", element: <WorkflowsPage /> },
      {
        path: "workflows/:workflowId/versions/:versionId/designer",
        element: <WorkflowCanvasPage />,
      },
      { path: "workflows/:workflowId", element: <WorkflowDetailsPage /> },
      { path: "workflow-designer", element: <WorkflowDesignerPage /> },
      { path: "executions", element: <ExecutionsPage /> },
      {
        path: "executions/:instanceId",
        element: <ExecutionDetailsPage />,
      },
      { path: "approvals", element: <ApprovalsPage /> },
      {
        path: "approvals/:taskId",
        element: <ApprovalDetailsPage />,
      },
      { path: "employees", element: <EmployeesPage /> },
      { path: "settings", element: <SettingsPage /> },
    ],
  },
  {
    path: "*",
    element: <NotFoundPage />,
  },
]);
