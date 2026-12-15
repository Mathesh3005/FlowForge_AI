// @vitest-environment jsdom

import axios, {
  AxiosHeaders,
  type AxiosAdapter,
  type AxiosResponse,
} from "axios";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import "@testing-library/jest-dom/vitest";
import { cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { MemoryRouter } from "react-router-dom";
import { AuthContext } from "../app/auth-context";
import type { CurrentUser, MembershipSummary } from "../lib/auth-api";
import { apiClient } from "../lib/api-client";
import type {
  ExecutionStatus,
  PageResponse,
  WorkflowInstanceSummary,
  WorkflowSummary,
} from "../lib/dashboard-api";
import { DashboardPage } from "./DashboardPage";

const tenantId = "37f640b8-7976-489c-a504-38bc34f77954";
const secondTenantId = "7465e5fb-2efc-4418-8fee-dd9cedad604b";
const permissions = [
  "WORKFLOW_READ",
  "WORKFLOW_CREATE",
  "WORKFLOW_RUN_READ",
  "APPROVAL_TASK_READ",
];
const statuses: ExecutionStatus[] = [
  "PENDING",
  "RUNNING",
  "WAITING_FOR_APPROVAL",
  "COMPLETED",
  "FAILED",
  "CANCELLED",
];

interface MockRequest {
  path: string;
  params: URLSearchParams;
}

interface MockResponse {
  data: unknown;
  status: number;
}

type MockResponder = (request: MockRequest) => MockResponse;

const workflow: WorkflowSummary = {
  id: "workflow-42",
  tenantId,
  name: "Order intake",
  description: "Order processing",
  status: "PUBLISHED",
  currentPublishedVersionId: "version-3",
  latestVersionNumber: 3,
  createdAt: "2025-01-01T10:00:00Z",
  updatedAt: "2025-01-03T10:00:00Z",
};

const execution: WorkflowInstanceSummary = {
  id: "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
  tenantId,
  workflowId: workflow.id,
  workflowVersionId: "version-3",
  requestedByMembershipId: "membership-1",
  status: "RUNNING",
  startedAt: "2025-01-04T10:00:00Z",
  completedAt: null,
  createdAt: "2025-01-04T10:00:00Z",
  updatedAt: "2025-01-04T10:00:00Z",
};

function page<T>(content: T[], totalElements: number, size = 5): PageResponse<T> {
  return {
    content,
    page: 0,
    size,
    totalElements,
    totalPages: totalElements === 0 ? 0 : Math.ceil(totalElements / size),
  };
}

function membership(
  id: string,
  name: string,
  grantedPermissions = permissions,
): MembershipSummary {
  return {
    tenantId: id,
    tenantName: name,
    membershipId: `membership-${id}`,
    status: "ACTIVE",
    roles: [],
    permissions: grantedPermissions,
  };
}

function errorResponse(status: number): MockResponse {
  return {
    status,
    data: {
      status,
      code: status === 403 ? "FORBIDDEN" : "INTERNAL_ERROR",
      detail: "Internal server diagnostic",
      instance: "/api/v1/dashboard",
      correlationId: "correlation-id",
      fieldErrors: [],
    },
  };
}

function defaultResponder({ path, params }: MockRequest): MockResponse {
  if (path.endsWith("/workflows")) {
    return {
      status: 200,
      data:
        params.get("status") === "PUBLISHED"
          ? page([workflow], 3, 1)
          : page([workflow], 7),
    };
  }
  if (path.endsWith("/workflow-instances")) {
    const status = params.get("status") as ExecutionStatus | null;
    if (status) {
      const count = status === "RUNNING" ? 1 : status === "FAILED" ? 2 : 0;
      return { status: 200, data: page([], count, 1) };
    }
    return { status: 200, data: page([execution], 3) };
  }
  if (path.endsWith("/workflow-instances/status-counts")) {
    return {
      status: 200,
      data: statuses.map((status) => ({
        status,
        count: activeExecutionStatuses.includes(status) ? 1 : 0,
      })),
    };
  }
  if (path.endsWith("/approval-tasks")) {
    return { status: 200, data: page([], 4, 1) };
  }
  return errorResponse(404);
}

const activeExecutionStatuses: ExecutionStatus[] = [
  "PENDING",
  "RUNNING",
  "WAITING_FOR_APPROVAL",
];

let responder: MockResponder = defaultResponder;
let responseDelay = 0;
let requests: MockRequest[] = [];
let originalAdapter: typeof apiClient.defaults.adapter;

const testAdapter: AxiosAdapter = async (config) => {
  if (responseDelay > 0) {
    await new Promise((resolve) => setTimeout(resolve, responseDelay));
  }
  const url = new URL(config.url ?? "/", "http://localhost");
  const params = new URLSearchParams(url.search);
  if (config.params instanceof URLSearchParams) {
    config.params.forEach((value, key) => params.set(key, value));
  } else if (typeof config.params === "object" && config.params !== null) {
    for (const [key, value] of Object.entries(
      config.params as Record<string, unknown>,
    )) {
      if (value !== undefined && value !== null) {
        params.set(key, String(value));
      }
    }
  }
  const request = { path: url.pathname, params };
  requests.push(request);
  const result = responder(request);
  const response: AxiosResponse = {
    data: result.data,
    status: result.status,
    statusText: "",
    headers: new AxiosHeaders(),
    config,
  };
  if (result.status >= 400) {
    throw new axios.AxiosError(
      "Request failed",
      undefined,
      config,
      undefined,
      response,
    );
  }
  return response;
};

function renderDashboard(memberships = [membership(tenantId, "Northwind")]) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const currentUser: CurrentUser = {
    id: "user-1",
    displayName: "Taylor",
    email: "taylor@example.test",
    memberships,
  };
  return render(
    <QueryClientProvider client={queryClient}>
      <AuthContext.Provider
        value={{
          currentUser,
          status: "authenticated",
          retry: () => undefined,
        }}
      >
        <MemoryRouter>
          <DashboardPage />
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

function getMetric(title: string) {
  const heading = screen.getByRole("heading", { name: title });
  const card = heading.closest("article");
  if (!card) throw new Error(`Missing metric card for ${title}`);
  return within(card);
}

beforeEach(() => {
  responder = defaultResponder;
  responseDelay = 0;
  requests = [];
  originalAdapter = apiClient.defaults.adapter;
  apiClient.defaults.adapter = testAdapter;
});

afterEach(() => {
  cleanup();
  apiClient.defaults.adapter = originalAdapter;
});

describe("DashboardPage", () => {
  it("shows loading skeletons while dashboard requests are pending", async () => {
    responseDelay = 100;
    renderDashboard();

    expect(
      screen.getByRole("status", { name: "Loading Total workflows" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("status", { name: "Loading workflow activity" }),
    ).toBeInTheDocument();
    await screen.findByText("Order intake");
  });

  it("shows tenant-scoped workflow and execution metrics with recent workflow activity", async () => {
    renderDashboard();

    await screen.findByText("Order intake");
    expect(
      screen.getByRole("heading", { name: "Welcome back, Taylor" }),
    ).toBeVisible();
    expect(screen.getByText("Northwind")).toBeVisible();
    expect(getMetric("Total workflows").getByText("7")).toBeVisible();
    expect(getMetric("Published workflows").getByText("3")).toBeVisible();
    expect(getMetric("Active executions").getByText("3")).toBeVisible();
    expect(getMetric("Pending approvals").getByText("4")).toBeVisible();
    expect(
      screen.getByRole("progressbar", { name: "Running executions" }),
    ).toHaveAttribute("aria-valuenow", "33.33333333333333");
    expect(
      screen.getByRole("link", { name: "Order intake" }),
    ).toHaveAttribute(
      "href",
      `/workflows/${workflow.id}?tenantId=${tenantId}`,
    );
    expect(
      screen.getByRole("link", { name: "Create workflow" }),
    ).toHaveAttribute("href", `/workflows?tenantId=${tenantId}`);
    expect(screen.getByTestId("dashboard-overview-grid")).toHaveClass(
      "grid-cols-1",
      "sm:grid-cols-2",
      "xl:grid-cols-4",
    );
    expect(requests.every(({ path }) => path.includes(tenantId))).toBe(true);
    expect(
      requests.filter(({ path }) => path.endsWith("/workflow-instances/status-counts")),
    ).toHaveLength(1);
    expect(
      requests.filter(
        ({ path, params }) =>
          path.endsWith("/workflow-instances") && params.has("status"),
      ),
    ).toHaveLength(0);
    expect(
      requests.filter(({ path }) => path.endsWith("/workflow-instances")),
    ).toHaveLength(0);
  });

  it("shows empty states when the APIs return no records", async () => {
    responder = ({ path }) => {
      if (path.endsWith("/workflows")) {
        return { status: 200, data: page([], 0, 1) };
      }
      if (path.endsWith("/workflow-instances")) {
        return { status: 200, data: page([], 0, 1) };
      }
      if (path.endsWith("/workflow-instances/status-counts")) {
        return {
          status: 200,
          data: statuses.map((status) => ({ status, count: 0 })),
        };
      }
      if (path.endsWith("/approval-tasks")) {
        return { status: 200, data: page([], 0, 1) };
      }
      return errorResponse(404);
    };
    renderDashboard();

    expect(await screen.findByText("No executions yet")).toBeVisible();
    expect(screen.getByText("No workflow activity yet")).toBeVisible();
    expect(
      screen.getByRole("link", { name: "Create a workflow" }),
    ).toHaveAttribute("href", `/workflows?tenantId=${tenantId}`);
    expect(getMetric("Total workflows").getByText("0")).toBeVisible();
    expect(getMetric("Pending approvals").getByText("0")).toBeVisible();
  });

  it("sanitizes backend failures and offers a retry", async () => {
    responder = (request) =>
      request.path.endsWith("/workflows")
        ? errorResponse(500)
        : defaultResponder(request);
    renderDashboard();

    expect(
      await screen.findByText("Workflow activity unavailable"),
    ).toBeVisible();
    expect(
      screen.getByText("Dashboard data is temporarily unavailable. Try again shortly."),
    ).toBeVisible();
    expect(screen.queryByText("Internal server diagnostic")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeVisible();
  });

  it("handles forbidden responses without exposing backend details", async () => {
    responder = (request) =>
      request.path.endsWith("/workflows")
        ? errorResponse(403)
        : defaultResponder(request);
    renderDashboard();

    expect(
      await screen.findByText(
        "Your current workspace membership does not allow access to this data.",
      ),
    ).toBeVisible();
    expect(screen.queryByText("Internal server diagnostic")).not.toBeInTheDocument();
  });

  it("does not make requests for data the membership cannot read", () => {
    renderDashboard([membership(tenantId, "Northwind", [])]);

    expect(requests).toHaveLength(0);
    expect(screen.getAllByText(/does not include/)).toHaveLength(2);
    expect(getMetric("Total workflows").getByText("—")).toBeVisible();
  });

  it("shows quick actions only when the selected membership has permission", async () => {
    renderDashboard([
      membership(tenantId, "Northwind", ["WORKFLOW_RUN_READ"]),
    ]);

    expect(await screen.findByRole("link", { name: "View executions" })).toBeVisible();
    expect(screen.queryByRole("link", { name: "Create workflow" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "View workflows" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Review approvals" })).not.toBeInTheDocument();
  });

  it("uses the selected active membership tenant for requests", async () => {
    const user = userEvent.setup();
    renderDashboard([
      membership(tenantId, "Northwind"),
      membership(secondTenantId, "Contoso"),
    ]);

    await screen.findByText("Order intake");
    await user.selectOptions(screen.getByLabelText("Workspace"), secondTenantId);

    await waitFor(() => {
      expect(requests.some(({ path }) => path.includes(secondTenantId))).toBe(true);
    });
  });

  it("keeps workflow links scoped to the selected membership tenant", async () => {
    responder = (request) => {
      const response = defaultResponder(request);
      if (
        request.path.endsWith("/workflows") &&
        request.params.get("status") === null
      ) {
        const workflowPage = response.data as PageResponse<WorkflowSummary>;
        return {
          ...response,
          data: {
            ...workflowPage,
            content: [{ ...workflow, tenantId: secondTenantId }],
          },
        };
      }
      return response;
    };
    renderDashboard();

    expect(await screen.findByRole("link", { name: "Order intake" })).toHaveAttribute(
      "href",
      `/workflows/${workflow.id}?tenantId=${tenantId}`,
    );
  });
});
