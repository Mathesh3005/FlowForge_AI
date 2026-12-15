// @vitest-environment jsdom

import {
  AxiosError,
  AxiosHeaders,
  type AxiosAdapter,
  type AxiosResponse,
} from "axios";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import "@testing-library/jest-dom/vitest";
import {
  cleanup,
  render,
  screen,
} from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeAll, beforeEach, describe, expect, it } from "vitest";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { AuthContext } from "../app/auth-context";
import type { CurrentUser, MembershipSummary } from "../lib/auth-api";
import { apiClient, clearCsrfToken } from "../lib/api-client";
import {
  executionStatuses,
  type WorkflowInstanceSummary,
} from "../lib/dashboard-api";
import type {
  WorkflowExecutionEvidence,
  WorkflowInstanceDetail,
} from "../lib/execution-api";
import type { PageResponse } from "../lib/workflow-api";
import { ExecutionDetailsPage } from "./ExecutionDetailsPage";
import { ExecutionsPage } from "./ExecutionsPage";

const tenantId = "37f640b8-7976-489c-a504-38bc34f77954";
const workflowId = "9fa88c45-ef75-40b0-bab0-3173b6ff33aa";
const executionId = "11111111-1111-4111-8111-111111111111";
const filteredPageOneId = "22222222-2222-4222-8222-222222222222";
const filteredPageTwoId = "33333333-3333-4333-8333-333333333333";
const fullPermissions = [
  "WORKFLOW_RUN_READ",
  "WORKFLOW_RUN_CANCEL",
  "WORKFLOW_READ",
];

interface MockRequest {
  method: string;
  path: string;
  params: URLSearchParams;
}

interface MockResponse {
  status: number;
  data: unknown;
}

type MockBackend = (request: MockRequest) => MockResponse;

const summary: WorkflowInstanceSummary = {
  id: executionId,
  tenantId,
  workflowId,
  workflowVersionId: "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
  requestedByMembershipId: "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
  status: "RUNNING",
  startedAt: "2025-02-02T10:15:00Z",
  completedAt: null,
  createdAt: "2025-02-02T10:14:00Z",
  updatedAt: "2025-02-02T10:15:00Z",
};

const secondPageSummary: WorkflowInstanceSummary = {
  ...summary,
  id: filteredPageTwoId,
};

const filteredPageTwoSummary: WorkflowInstanceSummary = {
  ...secondPageSummary,
  status: "FAILED",
  completedAt: "2025-02-02T10:19:00Z",
};

const filteredPageOneSummary: WorkflowInstanceSummary = {
  ...summary,
  id: filteredPageOneId,
  status: "FAILED",
  completedAt: "2025-02-02T10:18:00Z",
};

const detail: WorkflowInstanceDetail = {
  ...summary,
  inputData: { invoiceId: "INV-142" },
  contextData: { reviewStage: "finance" },
  outputData: null,
  correlationId: "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
};

const executionEvidence: WorkflowExecutionEvidence = {
  instanceId: executionId,
  workflowVersionId: summary.workflowVersionId,
  workflowVersionNumber: 4,
  status: "RUNNING",
  historyTruncated: false,
  steps: [
    {
      evidenceId: "step-evidence-1",
      stepKey: "validate-invoice",
      stepName: "Validate invoice",
      stepType: "TASK",
      executionStatus: "RUNNING",
      startedAt: "2025-02-02T10:15:00Z",
      completedAt: null,
      attemptCount: 1,
      errorCode: null,
      failureCategory: null,
      retryable: null,
      errorMessage: null,
      attempts: [],
    },
  ],
};

const failedExecutionEvidence: WorkflowExecutionEvidence = {
  ...executionEvidence,
  status: "FAILED",
  steps: [
    {
      ...executionEvidence.steps[0],
      executionStatus: "FAILED",
      completedAt: "2025-02-02T10:16:00Z",
      errorCode: "INVOICE_VALIDATION_FAILED",
      failureCategory: "APPLICATION_ERROR",
      errorMessage: "The invoice is missing a required reference.",
    },
  ],
};

function page<T>(
  content: T[],
  totalElements: number,
  currentPage: number,
  size: number,
): PageResponse<T> {
  return {
    content,
    page: currentPage,
    size,
    totalElements,
    totalPages: totalElements === 0 ? 0 : Math.ceil(totalElements / size),
  };
}

function membership(permissions = fullPermissions): MembershipSummary {
  return {
    tenantId,
    tenantName: "Northwind",
    membershipId: "membership-1",
    status: "ACTIVE",
    roles: [],
    permissions,
  };
}

function apiError(status: number, detail: string): MockResponse {
  return {
    status,
    data: {
      status,
      code: status === 403 ? "FORBIDDEN" : "INVALID_REQUEST",
      detail,
      instance: "/api/v1/tenants",
      correlationId: "execution-test-correlation",
      fieldErrors: [],
    },
  };
}

function defaultBackend({ method, path, params }: MockRequest): MockResponse {
  const instancePath = `/tenants/${tenantId}/workflow-instances`;
  if (method === "GET" && path === "/auth/csrf") {
    return {
      status: 200,
      data: { headerName: "X-FlowForge-CSRF", token: "test-csrf" },
    };
  }
  if (method === "GET" && path === instancePath) {
    const requestedPage = Number(params.get("page") ?? 0);
    const size = Number(params.get("size") ?? 20);
    const status = params.get("status");
    const requestedWorkflowId = params.get("workflowId");

    if (size === 1 && status) {
      return {
        status: 200,
        data: page([], status === "FAILED" ? 21 : 3, requestedPage, size),
      };
    }

    if (requestedWorkflowId && requestedWorkflowId !== workflowId) {
      return { status: 200, data: page([], 0, requestedPage, size) };
    }

    if (status === "FAILED") {
      return {
        status: 200,
        data: page(
          [
            requestedPage === 0
              ? filteredPageOneSummary
              : filteredPageTwoSummary,
          ],
          21,
          requestedPage,
          size,
        ),
      };
    }

    return {
      status: 200,
      data: page(
        [requestedPage === 0 ? summary : secondPageSummary],
        21,
        requestedPage,
        size,
      ),
    };
  }
  if (method === "GET" && path === `${instancePath}/status-counts`) {
    return {
      status: 200,
      data: executionStatuses.map((status) => ({
        status,
        count: status === "FAILED" ? 21 : status === "WAITING_FOR_APPROVAL" ? 3 : 0,
      })),
    };
  }
  if (method === "GET" && path === `${instancePath}/${executionId}/steps`) {
    return {
      status: 200,
      data:
        currentDetail.status === "FAILED"
          ? failedExecutionEvidence
          : { ...executionEvidence, status: currentDetail.status },
    };
  }
  if (method === "GET" && path === `${instancePath}/${executionId}`) {
    return { status: 200, data: currentDetail };
  }
  if (
    method === "POST" &&
    path === `${instancePath}/${executionId}/cancel`
  ) {
    currentDetail = {
      ...currentDetail,
      status: "CANCELLED",
      completedAt: "2025-02-02T10:20:00Z",
      updatedAt: "2025-02-02T10:20:00Z",
    };
    return { status: 200, data: currentDetail };
  }
  return apiError(404, "Resource not found.");
}

let backend: MockBackend = defaultBackend;
let requests: MockRequest[] = [];
let responseDelay = 0;
let currentDetail = detail;
const originalAdapter = apiClient.defaults.adapter;

const testAdapter: AxiosAdapter = async (config) => {
  if (responseDelay > 0) {
    await new Promise((resolve) => setTimeout(resolve, responseDelay));
  }
  const url = new URL(config.url ?? "/", "http://localhost");
  const path = url.pathname.replace(/^\/api\/v1(?=\/)/, "");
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
  const request: MockRequest = {
    method: (config.method ?? "get").toUpperCase(),
    path,
    params,
  };
  requests.push(request);
  const result = backend(request);
  const response: AxiosResponse = {
    data: result.data,
    status: result.status,
    statusText: "",
    headers: new AxiosHeaders(),
    config,
  };
  if (result.status >= 400) {
    throw new AxiosError(
      "The request failed.",
      "ERR_BAD_REQUEST",
      config,
      undefined,
      response,
    );
  }
  return response;
};

function renderExecutions(
  initialEntry = `/executions?tenantId=${tenantId}`,
  permissions = fullPermissions,
) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const currentUser: CurrentUser = {
    id: "user-1",
    displayName: "Taylor",
    email: "taylor@example.test",
    memberships: [membership(permissions)],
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
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route path="/executions" element={<ExecutionsPage />} />
            <Route
              path="/executions/:instanceId"
              element={<ExecutionDetailsPage />}
            />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

beforeAll(() => {
  if (!HTMLDialogElement.prototype.showModal) {
    Object.defineProperty(HTMLDialogElement.prototype, "showModal", {
      configurable: true,
      value: function (this: HTMLDialogElement) {
        this.open = true;
      },
    });
  }
  if (!HTMLDialogElement.prototype.close) {
    Object.defineProperty(HTMLDialogElement.prototype, "close", {
      configurable: true,
      value: function (this: HTMLDialogElement) {
        this.open = false;
      },
    });
  }
});

beforeEach(() => {
  backend = defaultBackend;
  requests = [];
  responseDelay = 0;
  currentDetail = detail;
  clearCsrfToken();
  apiClient.defaults.adapter = testAdapter;
});

afterEach(() => {
  cleanup();
  clearCsrfToken();
  apiClient.defaults.adapter = originalAdapter;
});

describe("execution monitoring", () => {
  it("loads tenant-scoped history and all backend-supported status counts", async () => {
    renderExecutions();

    expect(
      await screen.findByRole("link", { name: `Run ${executionId.slice(0, 8)}` }),
    ).toBeVisible();
    expect(screen.getByText(workflowId)).toBeVisible();
    expect(screen.getByText("In progress")).toBeVisible();
    expect(
      screen.getByRole("heading", { name: "Waiting for approval" }),
    ).toBeVisible();
    expect(
      requests.some(
        ({ path, params }) =>
          path === `/tenants/${tenantId}/workflow-instances` &&
          params.get("page") === "0" &&
          params.get("size") === "20",
      ),
    ).toBe(true);
    expect(
      requests.filter(
        ({ path }) =>
          path === `/tenants/${tenantId}/workflow-instances/status-counts`,
      ),
    ).toHaveLength(1);
    expect(
      requests.some(
        ({ path, params }) =>
          path === `/tenants/${tenantId}/workflow-instances` &&
          params.has("status") &&
          params.get("size") === "1",
      ),
    ).toBe(false);
  });

  it("applies supported status and workflow ID filters and paginates", async () => {
    const user = userEvent.setup();
    renderExecutions();

    await screen.findByRole("link", {
      name: `Run ${executionId.slice(0, 8)}`,
    });
    await user.selectOptions(screen.getByLabelText("Status"), "FAILED");
    await user.type(screen.getByLabelText("Workflow ID"), workflowId);
    await user.click(screen.getByRole("button", { name: "Apply filters" }));

    expect(
      await screen.findByRole("link", {
        name: `Run ${filteredPageOneId.slice(0, 8)}`,
      }),
    ).toBeVisible();
    expect(
      requests.some(
        ({ path, params }) =>
          path === `/tenants/${tenantId}/workflow-instances` &&
          params.get("status") === "FAILED" &&
          params.get("workflowId") === workflowId &&
          params.get("page") === "0",
      ),
    ).toBe(true);

    await user.click(screen.getByRole("button", { name: "Next" }));
    expect(
      await screen.findByRole("link", {
        name: `Run ${filteredPageTwoId.slice(0, 8)}`,
      }),
    ).toBeVisible();
    expect(
      requests.some(
        ({ path, params }) =>
          path === `/tenants/${tenantId}/workflow-instances` &&
          params.get("status") === "FAILED" &&
          params.get("workflowId") === workflowId &&
          params.get("page") === "1",
      ),
    ).toBe(true);
  });

  it("rejects malformed workflow IDs before making a filtered request", async () => {
    const user = userEvent.setup();
    renderExecutions();
    await screen.findByRole("link", {
      name: `Run ${executionId.slice(0, 8)}`,
    });
    const listRequestCount = requests.filter(
      ({ path }) => path === `/tenants/${tenantId}/workflow-instances`,
    ).length;

    await user.type(screen.getByLabelText("Workflow ID"), "not-a-uuid");
    await user.click(screen.getByRole("button", { name: "Apply filters" }));

    expect(screen.getByText("Enter a valid workflow ID.")).toBeVisible();
    expect(
      requests.filter(
        ({ path }) => path === `/tenants/${tenantId}/workflow-instances`,
      ),
    ).toHaveLength(listRequestCount);
  });

  it("shows loading, empty, and sanitized API error states", async () => {
    responseDelay = 80;
    renderExecutions();
    expect(
      screen.getByRole("status", { name: "Loading executions" }),
    ).toBeInTheDocument();
    expect(
      await screen.findByRole("link", {
        name: `Run ${executionId.slice(0, 8)}`,
      }),
    ).toBeVisible();
    cleanup();
    responseDelay = 0;

    backend = ({ method, path, params }) => {
      if (
        method === "GET" &&
        path === `/tenants/${tenantId}/workflow-instances` &&
        params.get("size") !== "1"
      ) {
        return { status: 200, data: page([], 0, 0, 20) };
      }
      return defaultBackend({ method, path, params });
    };
    renderExecutions();
    expect(await screen.findByText("No executions yet")).toBeVisible();
    cleanup();

    backend = ({ method, path, params }) => {
      if (
        method === "GET" &&
        path === `/tenants/${tenantId}/workflow-instances`
      ) {
        return apiError(403, "Sensitive backend authorization details.");
      }
      return defaultBackend({ method, path, params });
    };
    renderExecutions();
    expect(await screen.findByText("Access denied")).toBeVisible();
    expect(
      screen.queryByText("Sensitive backend authorization details."),
    ).not.toBeInTheDocument();
  });

  it("does not call execution APIs without WORKFLOW_RUN_READ", () => {
    renderExecutions(`/executions?tenantId=${tenantId}`, []);

    expect(screen.getByText("Access denied")).toBeVisible();
    expect(
      requests.some(({ path }) => path.includes("/workflow-instances")),
    ).toBe(false);
  });

  it("loads details and the tenant-scoped step execution timeline", async () => {
    renderExecutions(`/executions/${executionId}?tenantId=${tenantId}`);

    expect(await screen.findByRole("heading", { name: "Execution details" })).toBeVisible();
    expect(await screen.findByRole("region", { name: "Step execution timeline" })).toBeVisible();
    expect(screen.getByText("Validate invoice")).toBeVisible();
    expect(screen.getByLabelText("Step status: RUNNING")).toBeVisible();
    expect(
      requests.some(
        ({ method, path }) =>
          method === "GET" &&
          path ===
            `/tenants/${tenantId}/workflow-instances/${executionId}/steps`,
      ),
    ).toBe(true);
    expect(screen.queryByText("INV-142")).not.toBeInTheDocument();
    expect(screen.queryByText("finance")).not.toBeInTheDocument();
  });

  it("shows persisted failure reasons and evidence for failed executions", async () => {
    currentDetail = {
      ...detail,
      status: "FAILED",
      completedAt: "2025-02-02T10:16:00Z",
    };
    renderExecutions(`/executions/${executionId}?tenantId=${tenantId}`);

    expect(await screen.findByText("The invoice is missing a required reference.")).toBeVisible();
    expect(screen.getByText("INVOICE_VALIDATION_FAILED")).toBeVisible();
    expect(screen.getByRole("heading", { name: "AI failure explanation" })).toBeVisible();
    expect(
      requests.some(
        ({ method, path }) =>
          method === "GET" &&
          path === `/tenants/${tenantId}/workflow-instances/${executionId}/steps`,
      ),
    ).toBe(true);
  });

  it("sanitizes step-evidence errors and supports retry", async () => {
    let failEvidenceRequest = true;
    backend = (request) => {
      if (request.path.endsWith("/steps")) {
        return failEvidenceRequest
          ? apiError(500, "Sensitive stack trace details.")
          : { status: 200, data: executionEvidence };
      }
      return defaultBackend(request);
    };
    const user = userEvent.setup();
    renderExecutions(`/executions/${executionId}?tenantId=${tenantId}`);

    expect(
      await screen.findByText(
        "The execution service is temporarily unavailable. Try again shortly.",
      ),
    ).toBeVisible();
    expect(screen.queryByText("Sensitive stack trace details.")).not.toBeInTheDocument();

    failEvidenceRequest = false;
    await user.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("Validate invoice")).toBeVisible();
  });

  it("requires cancellation permission and confirmation before cancelling", async () => {
    const user = userEvent.setup();
    renderExecutions(
      `/executions/${executionId}?tenantId=${tenantId}`,
      ["WORKFLOW_RUN_READ"],
    );
    await screen.findByRole("heading", { name: "Execution details" });
    expect(
      screen.queryByRole("button", { name: "Cancel execution" }),
    ).not.toBeInTheDocument();
    expect(
      screen.getByText(/does not include WORKFLOW_RUN_CANCEL/),
    ).toBeVisible();
    cleanup();

    renderExecutions(`/executions/${executionId}?tenantId=${tenantId}`);
    await screen.findByRole("heading", { name: "Execution details" });
    await user.click(screen.getByRole("button", { name: "Cancel execution" }));
    expect(
      screen.getByRole("heading", { name: "Cancel workflow execution?" }),
    ).toBeVisible();
    expect(
      requests.some(({ method, path }) => method === "POST" && path.endsWith("/cancel")),
    ).toBe(false);

    await user.click(
      screen.getByRole("button", { name: "Confirm cancellation" }),
    );
    expect(await screen.findByText("Cancelled")).toBeVisible();
    expect(
      requests.some(
        ({ method, path }) =>
          method === "POST" &&
          path ===
            `/tenants/${tenantId}/workflow-instances/${executionId}/cancel`,
      ),
    ).toBe(true);
  });

  it("does not offer cancellation for terminal executions", async () => {
    currentDetail = {
      ...detail,
      status: "COMPLETED",
      completedAt: "2025-02-02T10:20:00Z",
    };
    renderExecutions(`/executions/${executionId}?tenantId=${tenantId}`);

    expect(
      await screen.findByRole("heading", { name: "Execution details" }),
    ).toBeVisible();
    expect(
      screen.queryByRole("button", { name: "Cancel execution" }),
    ).not.toBeInTheDocument();
    expect(
      requests.some(({ method, path }) => method === "POST" && path.endsWith("/cancel")),
    ).toBe(false);
  });

  it("keeps the confirmation open and sanitizes cancellation conflicts", async () => {
    backend = (request) => {
      if (request.method === "POST" && request.path.endsWith("/cancel")) {
        return apiError(409, "Backend state transition internals.");
      }
      return defaultBackend(request);
    };
    const user = userEvent.setup();
    renderExecutions(`/executions/${executionId}?tenantId=${tenantId}`);
    await screen.findByRole("heading", { name: "Execution details" });
    await user.click(screen.getByRole("button", { name: "Cancel execution" }));
    await user.click(
      screen.getByRole("button", { name: "Confirm cancellation" }),
    );

    expect(
      await screen.findByText(
        "This execution can no longer be cancelled. Refresh to see its current status.",
      ),
    ).toBeVisible();
    expect(
      screen.queryByText("Backend state transition internals."),
    ).not.toBeInTheDocument();
    expect(
      screen.getByRole("heading", { name: "Cancel workflow execution?" }),
    ).toBeVisible();
  });
});
