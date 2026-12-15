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
import type { ApprovalTaskSummary } from "../lib/dashboard-api";
import type { ApprovalDecisionSummary } from "../lib/approval-api";
import type { PageResponse } from "../lib/workflow-api";
import { ApprovalDetailsPage } from "./ApprovalDetailsPage";
import { ApprovalsPage } from "./ApprovalsPage";

const tenantId = "37f640b8-7976-489c-a504-38bc34f77954";
const taskId = "11111111-1111-4111-8111-111111111111";
const nextTaskId = "22222222-2222-4222-8222-222222222222";
const workflowId = "33333333-3333-4333-8333-333333333333";
const workflowVersionId = "44444444-4444-4444-8444-444444444444";
const workflowInstanceId = "55555555-5555-4555-8555-555555555555";
const stepExecutionId = "66666666-6666-4666-8666-666666666666";
const requesterMembershipId = "77777777-7777-4777-8777-777777777777";
const membershipId = "88888888-8888-4888-8888-888888888888";
const fullPermissions = [
  "APPROVAL_TASK_READ",
  "APPROVAL_DECIDE",
  "WORKFLOW_READ",
  "WORKFLOW_RUN_READ",
];

interface MockRequest {
  method: string;
  path: string;
  params: URLSearchParams;
  body: unknown;
}

interface MockResponse {
  status: number;
  data: unknown;
}

type MockBackend = (request: MockRequest) => MockResponse;

const pendingTask: ApprovalTaskSummary = {
  id: taskId,
  tenantId,
  workflowInstanceId,
  stepExecutionId,
  workflowDefinitionId: workflowId,
  workflowVersionId,
  requestedByMembershipId: requesterMembershipId,
  assignedToMembershipId: membershipId,
  assignedRoleCode: null,
  status: "PENDING",
  dueAt: "2999-01-01T10:00:00Z",
  createdAt: "2026-01-01T09:00:00Z",
  decidedAt: null,
};

const nextPendingTask: ApprovalTaskSummary = {
  ...pendingTask,
  id: nextTaskId,
};

const previousDecision: ApprovalDecisionSummary = {
  id: "99999999-9999-4999-8999-999999999999",
  approvalTaskId: taskId,
  decidedByMembershipId: membershipId,
  decision: "APPROVED",
  comment: "Reviewed and approved.",
  decidedAt: "2026-01-02T10:00:00Z",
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

function membership(
  permissions = fullPermissions,
  currentMembershipId = membershipId,
): MembershipSummary {
  return {
    tenantId,
    tenantName: "Northwind",
    membershipId: currentMembershipId,
    status: "ACTIVE",
    roles: ["FINANCE_REVIEWER"],
    permissions,
  };
}

function apiError(
  status: number,
  detail: string,
  fieldErrors: { field: string; code: string; message: string }[] = [],
): MockResponse {
  return {
    status,
    data: {
      status,
      code: status === 409 ? "APPROVAL_TASK_NOT_PENDING" : "INVALID_REQUEST",
      detail,
      instance: "/api/v1/tenants",
      correlationId: "approval-test-correlation",
      fieldErrors,
    },
  };
}

let currentTask = pendingTask;
let decisions: ApprovalDecisionSummary[] = [];
let backendError: MockResponse | null = null;
let emptyInbox = false;
let responseDelay = 0;
let requests: MockRequest[] = [];
let backend: MockBackend;
const originalAdapter = apiClient.defaults.adapter;

function defaultBackend({
  method,
  path,
  params,
  body,
}: MockRequest): MockResponse {
  const approvalPath = `/tenants/${tenantId}/approval-tasks`;
  if (method === "GET" && path === "/auth/csrf") {
    return {
      status: 200,
      data: { headerName: "X-FlowForge-CSRF", token: "test-csrf" },
    };
  }
  if (method === "GET" && path === approvalPath) {
    const requestedPage = Number(params.get("page") ?? 0);
    const size = Number(params.get("size") ?? 20);
    const content = emptyInbox
      ? []
      : currentTask.status === "PENDING"
        ? [requestedPage === 0 ? currentTask : nextPendingTask]
        : [];
    return {
      status: 200,
      data: page(content, emptyInbox ? 0 : 21, requestedPage, size),
    };
  }
  if (method === "GET" && path === `${approvalPath}/${taskId}/decisions`) {
    return { status: 200, data: decisions };
  }
  if (method === "GET" && path === `${approvalPath}/${taskId}`) {
    return { status: 200, data: currentTask };
  }
  if (
    method === "POST" &&
    (path === `${approvalPath}/${taskId}/approve` ||
      path === `${approvalPath}/${taskId}/reject`)
  ) {
    if (backendError) return backendError;
    const decision =
      path.endsWith("/approve") ? "APPROVED" : "REJECTED";
    const requestBody =
      typeof body === "object" && body !== null
        ? (body as { comment?: string | null })
        : {};
    const decidedAt = "2026-01-03T11:00:00Z";
    currentTask = {
      ...currentTask,
      status: decision,
      decidedAt,
    };
    decisions = [
      ...decisions,
      {
        id: "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
        approvalTaskId: taskId,
        decidedByMembershipId: membershipId,
        decision,
        comment: requestBody.comment ?? null,
        decidedAt,
      },
    ];
    return { status: 200, data: currentTask };
  }
  return apiError(404, "Resource not found.");
}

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
  let body: unknown = config.data;
  if (typeof body === "string") {
    try {
      body = JSON.parse(body) as unknown;
    } catch {
      body = config.data;
    }
  }
  const request: MockRequest = {
    method: (config.method ?? "get").toUpperCase(),
    path,
    params,
    body,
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

function renderApprovals(
  initialEntry = `/approvals?tenantId=${tenantId}`,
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
            <Route path="/approvals" element={<ApprovalsPage />} />
            <Route
              path="/approvals/:taskId"
              element={<ApprovalDetailsPage />}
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
  currentTask = pendingTask;
  decisions = [];
  backendError = null;
  emptyInbox = false;
  responseDelay = 0;
  requests = [];
  backend = defaultBackend;
  clearCsrfToken();
  apiClient.defaults.adapter = testAdapter;
});

afterEach(() => {
  cleanup();
  clearCsrfToken();
  apiClient.defaults.adapter = originalAdapter;
});

describe("approval inbox", () => {
  it("loads pending tasks, assignment, references, and paginated inbox results", async () => {
    currentTask = {
      ...pendingTask,
      assignedToMembershipId: null,
      assignedRoleCode: "FINANCE_REVIEWER",
    };
    const user = userEvent.setup();
    renderApprovals();

    expect(
      await screen.findByRole("link", { name: `Approval ${taskId.slice(0, 8)}` }),
    ).toBeVisible();
    expect(screen.getByText("Role FINANCE_REVIEWER")).toBeVisible();
    expect(screen.getByText(workflowInstanceId)).toBeVisible();
    expect(screen.getByText(stepExecutionId)).toBeVisible();
    expect(screen.getByText(requesterMembershipId)).toBeVisible();
    expect(screen.getByRole("columnheader", { name: "Step execution" })).toBeVisible();
    expect(screen.getByRole("columnheader", { name: "Requested by" })).toBeVisible();
    expect(screen.getByText("21")).toBeVisible();
    expect(
      requests.some(
        ({ path, params }) =>
          path === `/tenants/${tenantId}/approval-tasks` &&
          params.get("page") === "0" &&
          params.get("size") === "20" &&
          !params.has("status"),
      ),
    ).toBe(true);

    await user.click(screen.getByRole("button", { name: "Next" }));
    expect(
      await screen.findByRole("link", {
        name: `Approval ${nextTaskId.slice(0, 8)}`,
      }),
    ).toBeVisible();
    expect(
      requests.some(
        ({ path, params }) =>
          path === `/tenants/${tenantId}/approval-tasks` &&
          params.get("page") === "1" &&
          params.get("size") === "20",
      ),
    ).toBe(true);
  });

  it("shows loading, empty, and sanitized API error states", async () => {
    responseDelay = 60;
    renderApprovals();
    expect(screen.getByRole("status")).toHaveTextContent(
      "Loading your approval inbox",
    );
    expect(
      await screen.findByRole("link", {
        name: `Approval ${taskId.slice(0, 8)}`,
      }),
    ).toBeVisible();
    cleanup();

    responseDelay = 0;
    emptyInbox = true;
    renderApprovals();
    expect(await screen.findByText("No pending approvals")).toBeVisible();
    cleanup();

    emptyInbox = false;
    backend = ({ method, path, params, body }) => {
      if (method === "GET" && path.endsWith("/approval-tasks")) {
        return apiError(500, "Internal approval service diagnostics.");
      }
      return defaultBackend({ method, path, params, body });
    };
    renderApprovals();
    expect(
      await screen.findByText(
        "The approval service is temporarily unavailable. Try again shortly.",
      ),
    ).toBeVisible();
    expect(
      screen.queryByText("Internal approval service diagnostics."),
    ).not.toBeInTheDocument();
  });

  it("shows a detail skeleton while the approval task is loading", async () => {
    responseDelay = 60;
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);

    expect(screen.getByRole("status")).toHaveTextContent(
      "Loading approval details",
    );
    expect(
      await screen.findByRole("heading", { name: "Approval details" }),
    ).toBeVisible();
  });

  it("does not call inbox APIs without APPROVAL_TASK_READ", () => {
    renderApprovals(`/approvals?tenantId=${tenantId}`, []);

    expect(screen.getByText("Access denied")).toBeVisible();
    expect(
      requests.some(({ path }) => path.endsWith("/approval-tasks")),
    ).toBe(false);
  });

  it("loads approval metadata and the existing decision history", async () => {
    currentTask = {
      ...pendingTask,
      status: "APPROVED",
      decidedAt: "2026-01-02T10:00:00Z",
    };
    decisions = [previousDecision];
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);

    expect(
      await screen.findByRole("heading", { name: "Approval details" }),
    ).toBeVisible();
    expect(screen.getByText(requesterMembershipId)).toBeVisible();
    expect(screen.getByText(stepExecutionId)).toBeVisible();
    expect(screen.getByText("Reviewed and approved.")).toBeVisible();
    expect(
      requests.some(
        ({ method, path }) =>
          method === "GET" &&
          path === `/tenants/${tenantId}/approval-tasks/${taskId}`,
      ),
    ).toBe(true);
    expect(
      requests.some(
        ({ method, path }) =>
          method === "GET" &&
          path === `/tenants/${tenantId}/approval-tasks/${taskId}/decisions`,
      ),
    ).toBe(true);
  });

  it("requires confirmation and sends the optional approval comment", async () => {
    const user = userEvent.setup();
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);
    await screen.findByRole("heading", { name: "Approval details" });
    await user.click(screen.getByRole("button", { name: "Approve" }));
    expect(
      screen.getByRole("heading", { name: "Approve this task?" }),
    ).toBeVisible();
    expect(
      requests.some(({ method, path }) => method === "POST" && path.endsWith("/approve")),
    ).toBe(false);

    await user.click(
      screen.getByRole("button", { name: "Confirm approval" }),
    );
    expect(await screen.findByText("This task is no longer pending, so no further decision can be submitted.")).toBeVisible();
    expect(
      requests.some(
        ({ method, path, body }) =>
          method === "POST" &&
          path === `/tenants/${tenantId}/approval-tasks/${taskId}/approve` &&
          JSON.stringify(body) ===
            JSON.stringify({ comment: null }),
      ),
    ).toBe(true);
    expect(await screen.findByText("No comment provided.")).toBeVisible();
  });

  it("rejects a task and sends a normalized optional comment", async () => {
    const user = userEvent.setup();
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);
    await screen.findByRole("heading", { name: "Approval details" });
    await user.click(screen.getByRole("button", { name: "Reject" }));
    await user.type(
      screen.getByLabelText("Comment (optional)"),
      "   Needs revision.   ",
    );
    await user.click(
      screen.getByRole("button", { name: "Confirm rejection" }),
    );

    expect(
      await screen.findByText("Needs revision."),
    ).toBeVisible();
    expect(
      requests.some(
        ({ method, path, body }) =>
          method === "POST" &&
          path === `/tenants/${tenantId}/approval-tasks/${taskId}/reject` &&
          JSON.stringify(body) === JSON.stringify({ comment: "Needs revision." }),
      ),
    ).toBe(true);
  });

  it("shows backend field validation errors without closing the decision dialog", async () => {
    backendError = apiError(400, "Invalid decision request.", [
      {
        field: "comment",
        code: "SIZE",
        message: "Comment must not exceed 2,000 characters.",
      },
    ]);
    const user = userEvent.setup();
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);
    await screen.findByRole("heading", { name: "Approval details" });
    await user.click(screen.getByRole("button", { name: "Reject" }));
    await user.type(
      screen.getByLabelText("Comment (optional)"),
      "Needs revision.",
    );
    await user.click(
      screen.getByRole("button", { name: "Confirm rejection" }),
    );

    expect(
      await screen.findByText("Comment must not exceed 2,000 characters."),
    ).toBeVisible();
    expect(
      screen.getByRole("heading", { name: "Reject this task?" }),
    ).toBeVisible();
  });

  it("surfaces backend assignment or decision authorization failures safely", async () => {
    backendError = apiError(403, "Sensitive assignment policy details.");
    const user = userEvent.setup();
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);
    await screen.findByRole("heading", { name: "Approval details" });
    await user.click(screen.getByRole("button", { name: "Approve" }));
    await user.click(
      screen.getByRole("button", { name: "Confirm approval" }),
    );

    expect(
      await screen.findByText(
        "Your membership is not authorized for this task or is not assigned to it.",
      ),
    ).toBeVisible();
    expect(
      screen.queryByText("Sensitive assignment policy details."),
    ).not.toBeInTheDocument();
  });

  it("refreshes an already-decided task after a conflict", async () => {
    backendError = apiError(409, "Internal task transition details.");
    backend = (request) => {
      if (request.method === "POST" && request.path.endsWith("/approve")) {
        currentTask = {
          ...currentTask,
          status: "APPROVED",
          decidedAt: "2026-01-03T11:00:00Z",
        };
        return backendError ?? apiError(409, "Conflict.");
      }
      return defaultBackend(request);
    };
    const user = userEvent.setup();
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);
    await screen.findByRole("heading", { name: "Approval details" });
    await user.click(screen.getByRole("button", { name: "Approve" }));
    await user.click(
      screen.getByRole("button", { name: "Confirm approval" }),
    );

    expect(
      await screen.findAllByText(
        "This approval task is no longer pending. It may have been decided, cancelled, or expired.",
      ),
    ).not.toHaveLength(0);
    expect(
      screen.queryByText("Internal task transition details."),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "Approve" }),
    ).not.toBeInTheDocument();
  });

  it("handles EXPIRED tasks and surfaces a pending task past its due date", async () => {
    currentTask = {
      ...pendingTask,
      status: "EXPIRED",
      dueAt: "2000-01-01T00:00:00Z",
    };
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);
    expect(
      await screen.findByText("This approval task is marked expired by the backend and cannot be decided."),
    ).toBeVisible();
    expect(
      screen.queryByRole("button", { name: "Approve" }),
    ).not.toBeInTheDocument();
    cleanup();

    currentTask = {
      ...pendingTask,
      dueAt: "2000-01-01T00:00:00Z",
    };
    renderApprovals(`/approvals/${taskId}?tenantId=${tenantId}`);
    expect(await screen.findByText("Past due")).toBeVisible();
    expect(
      screen.getByText(/backend still reports this task as pending/),
    ).toBeVisible();
    expect(screen.getByRole("button", { name: "Approve" })).toBeVisible();
  });

  it("does not expose decision controls without APPROVAL_DECIDE", async () => {
    renderApprovals(
      `/approvals/${taskId}?tenantId=${tenantId}`,
      ["APPROVAL_TASK_READ"],
    );

    expect(
      await screen.findByText(
        "Your membership does not include APPROVAL_DECIDE access.",
      ),
    ).toBeVisible();
    expect(
      screen.queryByRole("button", { name: "Approve" }),
    ).not.toBeInTheDocument();
    expect(
      requests.some(({ method, path }) => method === "POST" && path.endsWith("/approve")),
    ).toBe(false);
  });
});
