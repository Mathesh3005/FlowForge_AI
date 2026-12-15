import { lazy, Suspense, type ReactNode } from "react";
import { createBrowserRouter } from "react-router-dom";
import { LoadingState } from "../components/ui";
import { RequireAuth } from "./RequireAuth";
import { AppLayout } from "../layout/AppLayout";

const DashboardPage = lazy(() =>
  import("../pages/DashboardPage").then((module) => ({ default: module.DashboardPage })),
);
const EmployeesPage = lazy(() =>
  import("../pages/EmployeesPage").then((module) => ({ default: module.EmployeesPage })),
);
const EmailVerificationPage = lazy(() =>
  import("../pages/EmailVerificationPage").then((module) => ({
    default: module.EmailVerificationPage,
  })),
);
const ExecutionDetailsPage = lazy(() =>
  import("../pages/ExecutionDetailsPage").then((module) => ({
    default: module.ExecutionDetailsPage,
  })),
);
const ExecutionsPage = lazy(() =>
  import("../pages/ExecutionsPage").then((module) => ({ default: module.ExecutionsPage })),
);
const ApprovalDetailsPage = lazy(() =>
  import("../pages/ApprovalDetailsPage").then((module) => ({
    default: module.ApprovalDetailsPage,
  })),
);
const ApprovalsPage = lazy(() =>
  import("../pages/ApprovalsPage").then((module) => ({ default: module.ApprovalsPage })),
);
const LoginPage = lazy(() =>
  import("../pages/LoginPage").then((module) => ({ default: module.LoginPage })),
);
const NotFoundPage = lazy(() =>
  import("../pages/NotFoundPage").then((module) => ({ default: module.NotFoundPage })),
);
const RegistrationPage = lazy(() =>
  import("../pages/RegistrationPage").then((module) => ({
    default: module.RegistrationPage,
  })),
);
const SettingsPage = lazy(() =>
  import("../pages/SettingsPage").then((module) => ({ default: module.SettingsPage })),
);
const WorkflowDesignerPage = lazy(() =>
  import("../pages/WorkflowDesignerPage").then((module) => ({
    default: module.WorkflowDesignerPage,
  })),
);
const WorkflowDetailsPage = lazy(() =>
  import("../pages/WorkflowDetailsPage").then((module) => ({
    default: module.WorkflowDetailsPage,
  })),
);
const WorkflowCanvasPage = lazy(() =>
  import("../pages/WorkflowCanvasPage").then((module) => ({
    default: module.WorkflowCanvasPage,
  })),
);
const WorkflowsPage = lazy(() =>
  import("../pages/WorkflowsPage").then((module) => ({ default: module.WorkflowsPage })),
);

function pageElement(page: ReactNode) {
  return (
    <Suspense fallback={<LoadingState label="Loading page…" />}>
      {page}
    </Suspense>
  );
}

export const router = createBrowserRouter([
  {
    path: "/login",
    element: pageElement(<LoginPage />),
  },
  {
    path: "/register",
    element: pageElement(<RegistrationPage />),
  },
  {
    path: "/verify-email",
    element: pageElement(<EmailVerificationPage />),
  },
  {
    path: "/",
    element: (
      <RequireAuth>
        <AppLayout />
      </RequireAuth>
    ),
    children: [
      { index: true, element: pageElement(<DashboardPage />) },
      { path: "workflows", element: pageElement(<WorkflowsPage />) },
      {
        path: "workflows/:workflowId/versions/:versionId/designer",
        element: pageElement(<WorkflowCanvasPage />),
      },
      { path: "workflows/:workflowId", element: pageElement(<WorkflowDetailsPage />) },
      { path: "workflow-designer", element: pageElement(<WorkflowDesignerPage />) },
      { path: "executions", element: pageElement(<ExecutionsPage />) },
      {
        path: "executions/:instanceId",
        element: pageElement(<ExecutionDetailsPage />),
      },
      { path: "approvals", element: pageElement(<ApprovalsPage />) },
      {
        path: "approvals/:taskId",
        element: pageElement(<ApprovalDetailsPage />),
      },
      { path: "employees", element: pageElement(<EmployeesPage />) },
      { path: "settings", element: pageElement(<SettingsPage />) },
    ],
  },
  {
    path: "*",
    element: pageElement(<NotFoundPage />),
  },
]);
