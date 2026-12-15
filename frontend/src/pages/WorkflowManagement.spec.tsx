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
  waitFor,
  within,
} from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeAll, beforeEach, describe, expect, it } from "vitest";
import {
  MemoryRouter,
  Route,
  Routes,
  useLocation,
} from "react-router-dom";
import { AuthContext } from "../app/auth-context";
import type { CurrentUser, MembershipSummary } from "../lib/auth-api";
import { apiClient, clearCsrfToken } from "../lib/api-client";
import type {
  PageResponse,
  WorkflowDetail,
  WorkflowStepType,
  WorkflowSummary,
  WorkflowVersionDetail,
  WorkflowVersionSummary,
} from "../lib/workflow-api";
import { WorkflowDetailsPage } from "./WorkflowDetailsPage";
import { WorkflowCanvasPage } from "./WorkflowCanvasPage";
import { WorkflowsPage } from "./WorkflowsPage";

const tenantId = "37f640b8-7976-489c-a504-38bc34f77954";
const workflowId = "workflow-100";
const draftVersionId = "version-draft";
const publishedVersionId = "version-published";
const fullPermissions = [
  "WORKFLOW_READ",
  "WORKFLOW_CREATE",
  "WORKFLOW_UPDATE",
  "WORKFLOW_PUBLISH",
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

const workflow: WorkflowSummary = {
  id: workflowId,
  tenantId,
  name: "Quarterly review",
  description: "Review quarterly reports",
  status: "PUBLISHED",
  currentPublishedVersionId: publishedVersionId,
  latestVersionNumber: 2,
  createdAt: "2025-01-01T10:00:00Z",
  updatedAt: "2025-01-05T10:00:00Z",
};

const draftSummary: WorkflowVersionSummary = {
  id: draftVersionId,
  versionNumber: 1,
  status: "DRAFT",
  triggerType: "MANUAL",
  publishedAt: null,
  createdAt: "2025-01-01T10:00:00Z",
};

const publishedSummary: WorkflowVersionSummary = {
  id: publishedVersionId,
  versionNumber: 2,
  status: "PUBLISHED",
  triggerType: "MANUAL",
  publishedAt: "2025-01-05T10:00:00Z",
  createdAt: "2025-01-03T10:00:00Z",
};

const workflowDetail: WorkflowDetail = {
  ...workflow,
  versions: [publishedSummary, draftSummary],
};

function step(
  id: string,
  stepKey: string,
  name: string,
  type: WorkflowStepType,
) {
  return {
    id,
    stepKey,
    name,
    type,
    configuration: {},
    positionX: 0,
    positionY: 0,
    createdAt: "2025-01-01T10:00:00Z",
  };
}

const draftVersion: WorkflowVersionDetail = {
  id: draftVersionId,
  workflowId,
  versionNumber: 1,
  status: "DRAFT",
  triggerType: "MANUAL",
  inputSchema: { type: "object" },
  definitionMetadata: {},
  createdByMembershipId: "membership-1",
  publishedByMembershipId: null,
  publishedAt: null,
  createdAt: "2025-01-01T10:00:00Z",
  steps: [
    step("step-start", "start", "Start", "START"),
    step("step-end", "end", "End", "END"),
  ],
  transitions: [
    {
      id: "transition-1",
      sourceStepId: "step-start",
      sourceStepKey: "start",
      targetStepId: "step-end",
      targetStepKey: "end",
      condition: null,
      priority: 0,
      createdAt: "2025-01-01T10:00:00Z",
    },
  ],
};

const publishedVersion: WorkflowVersionDetail = {
  ...draftVersion,
  id: publishedVersionId,
  versionNumber: 2,
  status: "PUBLISHED",
  publishedByMembershipId: "membership-1",
  publishedAt: "2025-01-05T10:00:00Z",
};

const aiGeneratedDraft: WorkflowVersionDetail = {
  ...draftVersion,
  id: "version-ai-generated",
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
  roles: string[] = [],
): MembershipSummary {
  return {
    tenantId,
    tenantName: "Northwind",
    membershipId: "membership-1",
    status: "ACTIVE",
    roles,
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
      correlationId: "workflow-test-correlation",
      fieldErrors:
        status === 400
          ? [
              {
                field: "name",
                code: "WORKFLOW_NAME_EXISTS",
                message: "A workflow with this name already exists.",
              },
            ]
          : [],
    },
  };
}

function defaultBackend({ method, path, params, body }: MockRequest): MockResponse {
  if (method === "GET" && path === "/auth/csrf") {
    return {
      status: 200,
      data: { headerName: "X-FlowForge-CSRF", token: "test-csrf" },
    };
  }
  if (method === "GET" && path.endsWith("/workflows")) {
    const currentPage = Number(params.get("page") ?? 0);
    const size = Number(params.get("size") ?? 20);
    const selectedWorkflow =
      currentPage === 0 ? workflow : { ...workflow, id: "workflow-next", name: "Vendor approvals" };
    return {
      status: 200,
      data: page([selectedWorkflow], 21, currentPage, size),
    };
  }
  if (method === "POST" && path.endsWith("/workflows")) {
    createdWorkflow = {
      ...workflow,
      id: "workflow-created",
      name: isRecord(body) && typeof body.name === "string" ? body.name : "",
      description:
        isRecord(body) && typeof body.description === "string"
          ? body.description
          : null,
      status: "DRAFT",
      currentPublishedVersionId: null,
      latestVersionNumber: 1,
    };
    return {
      status: 201,
      data: createdWorkflow,
    };
  }
  if (
    method === "GET" &&
    path.endsWith("/workflows/workflow-created") &&
    createdWorkflow
  ) {
    const newDraft = { ...draftSummary, id: "version-created", versionNumber: 1 };
    return {
      status: 200,
      data: { ...createdWorkflow, versions: [newDraft] },
    };
  }
  if (method === "GET" && path.endsWith(`/workflows/${workflowId}`)) {
    return { status: 200, data: workflowDetail };
  }
  if (
    method === "GET" &&
    path.endsWith(`/tenants/${tenantId}/roles`)
  ) {
    return {
      status: 200,
      data: [{ code: "APPROVER" }, { code: "FINANCE_REVIEWER" }],
    };
  }
  if (
    method === "POST" &&
    path.endsWith(`/workflows/${workflowId}/ai-drafts`)
  ) {
    return { status: 201, data: aiGeneratedDraft };
  }
  if (
    method === "POST" &&
    path.endsWith(`/workflows/${workflowId}/ai-assistant/messages`)
  ) {
    return {
      status: 200,
      data: {
        answer: "The definition routes work from the start step to the end step.",
        keyPoints: ["The workflow has a start and an end step."],
        referencedStepKeys: ["start", "end"],
        limitations: ["Runtime history is not available."],
      },
    };
  }
  if (
    method === "GET" &&
    path.endsWith(`/workflows/${workflowId}/versions/${aiGeneratedDraft.id}`)
  ) {
    return { status: 200, data: aiGeneratedDraft };
  }
  if (method === "GET" && path.endsWith(`/workflows/${workflowId}/versions/${draftVersionId}`)) {
    return { status: 200, data: draftVersion };
  }
  if (method === "GET" && path.endsWith("/workflows/workflow-created/versions/version-created")) {
    return {
      status: 200,
      data: {
        ...draftVersion,
        id: "version-created",
        workflowId: "workflow-created",
      },
    };
  }
  if (method === "GET" && path.endsWith(`/workflows/${workflowId}/versions/${publishedVersionId}`)) {
    return { status: 200, data: publishedVersion };
  }
  if (method === "POST" && path.endsWith("/validation")) {
    return { status: 200, data: { valid: true, issues: [] } };
  }
  if (method === "POST" && path.endsWith("/publish")) {
    return { status: 200, data: { ...draftVersion, status: "PUBLISHED" } };
  }
  if (method === "POST" && path.endsWith("/retire")) {
    return { status: 200, data: { ...publishedVersion, status: "RETIRED" } };
  }
  if (method === "PUT" && path.endsWith("/definition")) {
    return { status: 200, data: draftVersion };
  }
  if (method === "PUT" && path.endsWith(`/workflows/${workflowId}`)) {
    return { status: 200, data: workflow };
  }
  if (method === "POST" && path.endsWith("/versions")) {
    return {
      status: 201,
      data: { ...draftVersion, id: "version-created", versionNumber: 3 },
    };
  }
  if (method === "POST" && path.endsWith("/activate")) {
    return { status: 200, data: { ...workflow, status: "PUBLISHED" } };
  }
  return apiError(404, "Resource not found.");
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

let backend: MockBackend = defaultBackend;
let requests: MockRequest[] = [];
let responseDelay = 0;
let createdWorkflow: WorkflowSummary | null = null;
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

function renderWorkflows(
  initialEntry = `/workflows?tenantId=${tenantId}`,
  permissions = fullPermissions,
  roles: string[] = [],
) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  const currentUser: CurrentUser = {
    id: "user-1",
    displayName: "Taylor",
    email: "taylor@example.test",
    memberships: [membership(permissions, roles)],
  };
  function CurrentLocation() {
    const location = useLocation();
    return (
      <output data-testid="current-location">
        {location.pathname}
        {location.search}
      </output>
    );
  }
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
            <Route path="/workflows" element={<WorkflowsPage />} />
            <Route
              path="/workflows/:workflowId"
              element={<WorkflowDetailsPage />}
            />
            <Route
              path="/workflows/:workflowId/versions/:versionId/designer"
              element={<WorkflowCanvasPage />}
            />
          </Routes>
          <CurrentLocation />
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

beforeAll(() => {
  if (!globalThis.ResizeObserver) {
    globalThis.ResizeObserver = class {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  }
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
  createdWorkflow = null;
  clearCsrfToken();
  apiClient.defaults.adapter = testAdapter;
});

afterEach(() => {
  cleanup();
  clearCsrfToken();
  apiClient.defaults.adapter = originalAdapter;
});

describe("workflow management", () => {
  it("loads workflows and paginates with the backend page contract", async () => {
    const user = userEvent.setup();
    renderWorkflows();

    expect(await screen.findByText("Quarterly review")).toBeVisible();
    expect(
      requests.some(
        ({ path, params }) =>
          path.endsWith("/workflows") &&
          params.get("page") === "0" &&
          params.get("size") === "20",
      ),
    ).toBe(true);

    await user.click(screen.getByRole("button", { name: "Next" }));
    expect(await screen.findByText("Vendor approvals")).toBeVisible();
    expect(
      requests.some(
        ({ path, params }) =>
          path.endsWith("/workflows") && params.get("page") === "1",
      ),
    ).toBe(true);
  });

  it("shows workflow summary cards and applies the selected sort to the API query", async () => {
    const user = userEvent.setup();
    renderWorkflows();

    const workflowLink = await screen.findByRole("link", {
      name: "Quarterly review",
    });
    const workflowCard = workflowLink.closest("article");
    if (!workflowCard) throw new Error("Missing workflow summary card.");
    expect(
      within(workflowCard).getByText("Review quarterly reports"),
    ).toBeVisible();
    expect(within(workflowCard).getByText("PUBLISHED")).toBeVisible();
    expect(within(workflowCard).getByText("v2")).toBeVisible();
    expect(within(workflowCard).getByText("Last updated")).toBeVisible();

    await user.selectOptions(screen.getByLabelText("Sort by"), "name:asc");
    await waitFor(() => {
      expect(
        requests.some(
          ({ path, params }) =>
            path.endsWith("/workflows") &&
            params.get("sort") === "name" &&
            params.get("direction") === "asc",
        ),
      ).toBe(true);
    });
  });

  it("sends supported search and status filters to the list endpoint", async () => {
    const user = userEvent.setup();
    renderWorkflows();

    await screen.findByText("Quarterly review");
    await user.type(screen.getByLabelText("Search workflows"), "quarter");
    await user.click(screen.getByRole("button", { name: "Search" }));
    await waitFor(() => {
      expect(
        requests.some(
          ({ path, params }) =>
            path.endsWith("/workflows") && params.get("search") === "quarter",
        ),
      ).toBe(true);
    });

    await user.selectOptions(screen.getByLabelText("Status"), "PUBLISHED");
    await waitFor(() => {
      expect(
        requests.some(
          ({ path, params }) =>
            path.endsWith("/workflows") &&
            params.get("search") === "quarter" &&
            params.get("status") === "PUBLISHED" &&
            params.get("page") === "0",
        ),
      ).toBe(true);
    });
  });

  it("shows loading and empty states for an empty list", async () => {
    responseDelay = 80;
    backend = (request) => {
      if (request.path === "/auth/csrf") return defaultBackend(request);
      if (request.method === "GET" && request.path.endsWith("/workflows")) {
        return {
          status: 200,
          data: page([], 0, 0, Number(request.params.get("size") ?? 20)),
        };
      }
      return defaultBackend(request);
    };
    renderWorkflows();

    expect(
      screen.getByRole("status", { name: "Loading workflows" }),
    ).toBeInTheDocument();
    expect(await screen.findByText("No workflows yet")).toBeVisible();
    expect(
      screen.getByRole("button", { name: "Create your first workflow" }),
    ).toBeVisible();
  });

  it("shows a sanitized API failure and a clear permission-denied state", async () => {
    backend = (request) =>
      request.method === "GET" && request.path.endsWith("/workflows")
        ? apiError(500, "Internal database details")
        : defaultBackend(request);
    renderWorkflows();

    expect(await screen.findByText("Workflows unavailable")).toBeVisible();
    expect(
      screen.getByText(
        "The workflow service is temporarily unavailable. Try again shortly.",
      ),
    ).toBeVisible();
    expect(screen.queryByText("Internal database details")).not.toBeInTheDocument();

    cleanup();
    requests = [];
    renderWorkflows(`/workflows?tenantId=${tenantId}`, ["WORKFLOW_CREATE"]);
    expect(await screen.findByText(/does not include WORKFLOW_READ/)).toBeVisible();
    expect(requests).toHaveLength(0);
  });

  it("creates a MANUAL workflow and opens its details", async () => {
    const user = userEvent.setup();
    renderWorkflows();

    await user.click(screen.getByRole("button", { name: "Create workflow" }));
    const dialog = screen.getByRole("dialog", { name: "Create workflow" });
    await user.type(
      within(dialog).getByLabelText("Workflow name"),
      "Audit preparation",
    );
    await user.click(
      within(dialog).getByRole("button", { name: "Create workflow" }),
    );

    expect(await screen.findByText("Audit preparation")).toBeVisible();
    const createRequest = requests.find(
      (request) =>
        request.method === "POST" && request.path.endsWith("/workflows"),
    );
    expect(createRequest?.body).toEqual({
      name: "Audit preparation",
      description: null,
      triggerType: "MANUAL",
    });
    expect(screen.getByTestId("current-location")).toHaveTextContent(
      `/workflows/workflow-created?tenantId=${tenantId}`,
    );
  });

  it("shows backend field validation errors when creation fails", async () => {
    const user = userEvent.setup();
    backend = (request) =>
      request.method === "POST" && request.path.endsWith("/workflows")
        ? apiError(400, "The workflow could not be created.")
        : defaultBackend(request);
    renderWorkflows();

    await user.click(screen.getByRole("button", { name: "Create workflow" }));
    const dialog = screen.getByRole("dialog", { name: "Create workflow" });
    await user.type(
      within(dialog).getByLabelText("Workflow name"),
      "Duplicate workflow",
    );
    await user.click(
      within(dialog).getByRole("button", { name: "Create workflow" }),
    );

    expect(
      await within(dialog).findByText(
        "A workflow with this name already exists.",
      ),
    ).toBeVisible();
    expect(
      screen.getByText("The workflow could not be created."),
    ).toBeVisible();
  });

  it("shows workflow metadata and available version lifecycle data", async () => {
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);

    expect(await screen.findByText("Quarterly review")).toBeVisible();
    expect(
      screen.getByText("Review quarterly reports", { selector: "p" }),
    ).toBeVisible();
    expect(screen.getByText("Version 2", { selector: "span" })).toBeVisible();
    expect(screen.getByText("Version 1", { selector: "span" })).toBeVisible();
    expect(screen.getByText("Current published")).toBeVisible();
    expect(screen.getByText("Current")).toBeVisible();
    expect(screen.getByText("Published versions are immutable.")).toBeVisible();
    expect(
      requests.some(
        ({ method, path }) =>
          method === "GET" && path.endsWith(`/workflows/${workflowId}`),
      ),
    ).toBe(true);
    await waitFor(() =>
      expect(
        requests.some(
        ({ method, path }) =>
          method === "GET" &&
          path.endsWith(`/workflows/${workflowId}/versions/${publishedVersionId}`),
        ),
      ).toBe(true),
    );
  });

  it("allows draft definition edits but keeps published versions immutable", async () => {
    const user = userEvent.setup();
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);

    await screen.findByText("Quarterly review");
    await user.click(
      screen.getByRole("button", { name: "View version" }),
    );
    await user.click(
      await screen.findByRole("button", { name: "Edit draft definition" }),
    );
    const editor = screen.getByRole("dialog", { name: "Edit draft definition" });
    await user.click(within(editor).getByRole("button", { name: "Save draft" }));

    await waitFor(() => {
      expect(
        requests.some(
          ({ method, path }) =>
            method === "PUT" &&
            path.endsWith(
              `/workflows/${workflowId}/versions/${draftVersionId}/definition`,
            ),
        ),
      ).toBe(true);
    });
    const definitionRequest = requests.find(
      ({ method, path }) =>
        method === "PUT" && path.endsWith("/definition"),
    );
    expect(definitionRequest?.body).toMatchObject({
      triggerType: "MANUAL",
      inputSchema: { type: "object" },
      definitionMetadata: {},
      steps: [
        {
          stepKey: "start",
          name: "Start",
          type: "START",
          configuration: {},
          positionX: 0,
          positionY: 0,
        },
        {
          stepKey: "end",
          name: "End",
          type: "END",
          configuration: {},
          positionX: 0,
          positionY: 0,
        },
      ],
      transitions: [
        {
          sourceStepKey: "start",
          targetStepKey: "end",
          condition: null,
          priority: 0,
        },
      ],
    });

    await user.click(screen.getByRole("button", { name: "View version" }));
    expect(
      await screen.findByText("Published versions are immutable."),
    ).toBeVisible();
    expect(
      screen.queryByRole("button", { name: "Edit draft definition" }),
    ).not.toBeInTheDocument();
  });

  it("requires confirmation and backend validation before publishing", async () => {
    const user = userEvent.setup();
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);

    await screen.findByText("Quarterly review");
    await user.click(
      screen.getByRole("button", { name: "View version" }),
    );
    await user.click(await screen.findByRole("button", { name: "Publish version" }));
    const confirmation = screen.getByRole("dialog", {
      name: "Publish version 1?",
    });
    await user.click(
      within(confirmation).getByRole("button", {
        name: "Validate and publish",
      }),
    );

    await waitFor(() => {
      expect(
        requests.some(
          ({ method, path }) =>
            method === "POST" &&
            path.endsWith(`/versions/${draftVersionId}/validation`),
        ),
      ).toBe(true);
      expect(
        requests.some(
          ({ method, path }) =>
            method === "POST" &&
            path.endsWith(`/versions/${draftVersionId}/publish`),
        ),
      ).toBe(true);
    });
  });

  it("requires confirmation before retiring a published version", async () => {
    const user = userEvent.setup();
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);

    await screen.findByText("Quarterly review");
    await user.click(screen.getByRole("button", { name: "Retire version" }));
    const confirmation = screen.getByRole("dialog", {
      name: "Retire version 2?",
    });
    await user.click(
      within(confirmation).getByRole("button", { name: "Retire version" }),
    );

    await waitFor(() => {
      expect(
        requests.some(
          ({ method, path }) =>
            method === "POST" &&
            path.endsWith(`/versions/${publishedVersionId}/retire`),
        ),
      ).toBe(true);
    });
  });

  it("gates publish and retire controls by membership permission", async () => {
    const user = userEvent.setup();
    renderWorkflows(
      `/workflows/${workflowId}?tenantId=${tenantId}`,
      ["WORKFLOW_READ", "WORKFLOW_UPDATE"],
    );

    await screen.findByText("Quarterly review");
    expect(
      screen.queryByRole("button", { name: "Retire version" }),
    ).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "View version" }));
    expect(
      await screen.findByText(/does not include WORKFLOW_PUBLISH/),
    ).toBeVisible();
    expect(
      screen.queryByRole("button", { name: "Publish version" }),
    ).not.toBeInTheDocument();
  });

  it("loads a draft, creates and edits a node, and saves the backend definition shape", async () => {
    const user = userEvent.setup();
    renderWorkflows(
      `/workflows/${workflowId}/versions/${draftVersionId}/designer?tenantId=${tenantId}`,
    );

    expect(await screen.findByRole("heading", { name: "Workflow designer" })).toBeVisible();
    expect(
      requests.some(
        ({ method, path }) =>
          method === "GET" &&
          path.endsWith(`/workflows/${workflowId}/versions/${draftVersionId}`),
      ),
    ).toBe(true);

    await user.click(screen.getByRole("button", { name: /^TASK$/ }));
    const stepName = screen.getByLabelText("Step name");
    await user.clear(stepName);
    await user.type(stepName, "Set approval status");
    await user.click(screen.getByRole("button", { name: "Save draft" }));

    await waitFor(() => {
      const request = requests.find(
        ({ method, path }) =>
          method === "PUT" &&
          path.endsWith(`/versions/${draftVersionId}/definition`),
      );
      expect(request).toBeDefined();
      expect(request?.body).toMatchObject({
        triggerType: "MANUAL",
        inputSchema: { type: "object" },
        definitionMetadata: {},
        steps: expect.arrayContaining([
          expect.objectContaining({
            name: "Set approval status",
            type: "TASK",
            configuration: { key: "contextKey", value: "" },
            positionX: expect.any(Number),
            positionY: expect.any(Number),
          }),
        ]),
        transitions: [
          {
            sourceStepKey: "start",
            targetStepKey: "end",
            condition: null,
            priority: 0,
          },
        ],
      });
    });
  });

  it("shows a loading state while the draft is restored", async () => {
    responseDelay = 40;
    renderWorkflows(
      `/workflows/${workflowId}/versions/${draftVersionId}/designer?tenantId=${tenantId}`,
    );

    expect(await screen.findByText("Loading workflow draft…")).toBeVisible();
    expect(
      await screen.findByRole("heading", { name: "Workflow designer" }),
    ).toBeVisible();
  });

  it("shows backend graph validation issues and blocks publication", async () => {
    const user = userEvent.setup();
    backend = (request) => {
      if (request.method === "POST" && request.path.endsWith("/validation")) {
        return {
          status: 200,
          data: {
            valid: false,
            issues: [
              {
                code: "END_REQUIRED",
                path: "steps",
                message: "A workflow version must contain at least one END step.",
              },
              {
                code: "INVALID_STEP_CONFIGURATION",
                path: "steps[0].configuration",
                message: "A workflow step has an invalid configuration.",
              },
            ],
          },
        };
      }
      return defaultBackend(request);
    };
    renderWorkflows(
      `/workflows/${workflowId}/versions/${draftVersionId}/designer?tenantId=${tenantId}`,
    );

    await user.click(await screen.findByRole("button", { name: "Validate" }));
    expect(
      await screen.findByText("The workflow has validation issues."),
    ).toBeVisible();
    expect(
      screen.getByText("A workflow version must contain at least one END step."),
    ).toBeVisible();
    expect(
      screen.getByText("A workflow step has an invalid configuration."),
    ).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Inspect step start" }));
    expect(screen.getByLabelText("Step name")).toHaveValue("Start");
    expect(
      requests.some(
        ({ method, path }) =>
          method === "POST" && path.endsWith(`/versions/${draftVersionId}/publish`),
      ),
    ).toBe(false);
  });

  it("deletes a selected node and preserves unrelated transitions", async () => {
    const user = userEvent.setup();
    renderWorkflows(
      `/workflows/${workflowId}/versions/${draftVersionId}/designer?tenantId=${tenantId}`,
    );

    await screen.findByRole("heading", { name: "Workflow designer" });
    await user.click(screen.getByRole("button", { name: /^TASK$/ }));
    expect(screen.getByRole("button", { name: "Delete selected" })).toBeEnabled();
    await user.click(screen.getByRole("button", { name: "Delete selected" }));
    expect(screen.getByRole("button", { name: "Delete selected" })).toBeDisabled();
    await user.click(screen.getByRole("button", { name: "Save draft" }));

    await waitFor(() =>
      expect(
        requests.some(
          ({ method, path }) =>
            method === "PUT" &&
            path.endsWith(`/versions/${draftVersionId}/definition`),
        ),
      ).toBe(true),
    );
    const request = requests.find(
      ({ method, path }) =>
        method === "PUT" &&
        path.endsWith(`/versions/${draftVersionId}/definition`),
    );
    if (!isRecord(request?.body) || !Array.isArray(request.body.steps)) {
      throw new Error("The draft definition request was not serialized.");
    }
    expect(
      request.body.steps.map((item) =>
        isRecord(item) ? item.stepKey : undefined,
      ),
    ).toEqual(["start", "end"]);
    expect(request.body.transitions).toEqual([
      {
        sourceStepKey: "start",
        targetStepKey: "end",
        condition: null,
        priority: 0,
      },
    ]);
  });

  it("validates before publishing a clean draft when the membership has publish permission", async () => {
    const user = userEvent.setup();
    renderWorkflows(
      `/workflows/${workflowId}/versions/${draftVersionId}/designer?tenantId=${tenantId}`,
      ["WORKFLOW_READ", "WORKFLOW_PUBLISH"],
    );

    await user.click(
      await screen.findByRole("button", { name: "Publish version" }),
    );
    const confirmation = screen.getByRole("dialog", {
      name: "Publish version 1?",
    });
    await user.click(
      within(confirmation).getByRole("button", {
        name: "Validate and publish",
      }),
    );

    await waitFor(() => {
      const validationIndex = requests.findIndex(
        ({ method, path }) =>
          method === "POST" && path.endsWith(`/versions/${draftVersionId}/validation`),
      );
      const publishIndex = requests.findIndex(
        ({ method, path }) =>
          method === "POST" && path.endsWith(`/versions/${draftVersionId}/publish`),
      );
      expect(validationIndex).toBeGreaterThanOrEqual(0);
      expect(publishIndex).toBeGreaterThan(validationIndex);
    });
  });

  it("keeps the visual editor read-only without update permission", async () => {
    renderWorkflows(
      `/workflows/${workflowId}/versions/${draftVersionId}/designer?tenantId=${tenantId}`,
      ["WORKFLOW_READ"],
    );

    expect(await screen.findByText(/does not include WORKFLOW_UPDATE/)).toBeVisible();
    expect(screen.getByRole("button", { name: /^TASK$/ })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Save draft" })).toBeDisabled();
    expect(
      screen.queryByRole("button", { name: "Publish version" }),
    ).not.toBeInTheDocument();
  });

  it("shows a sanitized error when the draft cannot be loaded", async () => {
    backend = (request) => {
      if (
        request.method === "GET" &&
        request.path.endsWith(`/versions/${draftVersionId}`)
      ) {
        return apiError(500, "Internal database details");
      }
      return defaultBackend(request);
    };
    renderWorkflows(
      `/workflows/${workflowId}/versions/${draftVersionId}/designer?tenantId=${tenantId}`,
    );

    expect(
      await screen.findByText(
        "The workflow service is temporarily unavailable. Try again shortly.",
      ),
    ).toBeVisible();
  });

  it("generates a draft with an available role and opens it in the designer", async () => {
    const user = userEvent.setup();
    const prompt = "Review expense submissions and set a decision status.";
    renderWorkflows(
      `/workflows/${workflowId}?tenantId=${tenantId}`,
      fullPermissions,
      [],
    );

    await user.click(
      await screen.findByRole("button", { name: "Generate draft with AI" }),
    );
    const dialog = screen.getByRole("dialog", {
      name: "Generate workflow draft",
    });
    expect(
      within(dialog).getByText(/sent to the configured Gemini provider/i),
    ).toBeVisible();
    const roleSelector = within(dialog).getByLabelText(
      "Approval role (optional)",
    );
    expect(roleSelector).toHaveTextContent("APPROVER");
    expect(roleSelector).toHaveTextContent("FINANCE_REVIEWER");
    await user.selectOptions(roleSelector, "APPROVER");
    await user.type(
      within(dialog).getByRole("textbox", { name: "Describe the workflow" }),
      prompt,
    );

    responseDelay = 100;
    await user.click(
      within(dialog).getByRole("button", { name: "Generate draft" }),
    );
    expect(
      within(dialog).getByRole("button", { name: "Generating draft…" }),
    ).toBeDisabled();

    await waitFor(() => {
      const request = requests.find(
        ({ method, path }) =>
          method === "POST" &&
          path.endsWith(`/workflows/${workflowId}/ai-drafts`),
      );
      expect(request?.body).toEqual({
        prompt,
        approvalRoleCode: "APPROVER",
      });
    });
    await waitFor(() =>
      expect(screen.getByTestId("current-location")).toHaveTextContent(
        `/workflows/${workflowId}/versions/${aiGeneratedDraft.id}/designer?tenantId=${tenantId}`,
      ),
    );
    expect(
      await screen.findByRole("button", { name: "Save draft" }),
    ).toBeVisible();
  });

  it("does not offer membership roles when the tenant role catalog is unauthorized", async () => {
    const user = userEvent.setup();
    backend = (request) => {
      if (
        request.method === "GET" &&
        request.path.endsWith(`/tenants/${tenantId}/roles`)
      ) {
        return apiError(403, "Tenant role catalog access denied");
      }
      return defaultBackend(request);
    };
    renderWorkflows(
      `/workflows/${workflowId}?tenantId=${tenantId}`,
      fullPermissions,
      ["MEMBERSHIP_ONLY_ROLE"],
    );

    await user.click(
      await screen.findByRole("button", { name: "Generate draft with AI" }),
    );
    const dialog = screen.getByRole("dialog", {
      name: "Generate workflow draft",
    });
    expect(
      await within(dialog).findByText(/Approval roles are unavailable\./),
    ).toBeVisible();
    expect(
      within(dialog).queryByLabelText("Approval role (optional)"),
    ).not.toBeInTheDocument();
    expect(dialog).not.toHaveTextContent("MEMBERSHIP_ONLY_ROLE");
  });

  it("surfaces a safe backend rejection when a selected role is no longer available", async () => {
    const user = userEvent.setup();
    backend = (request) => {
      if (
        request.method === "POST" &&
        request.path.endsWith(`/workflows/${workflowId}/ai-drafts`)
      ) {
        return apiError(404, "Sensitive role lookup details");
      }
      return defaultBackend(request);
    };
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);

    await user.click(
      await screen.findByRole("button", { name: "Generate draft with AI" }),
    );
    const dialog = screen.getByRole("dialog", {
      name: "Generate workflow draft",
    });
    const roleSelector = await within(dialog).findByLabelText(
      "Approval role (optional)",
    );
    await user.selectOptions(roleSelector, "APPROVER");
    await user.type(
      within(dialog).getByRole("textbox", { name: "Describe the workflow" }),
      "Route a review to an approval role.",
    );
    await user.click(
      within(dialog).getByRole("button", { name: "Generate draft" }),
    );

    const error = await within(dialog).findByRole("alert");
    expect(error).toBeVisible();
    expect(error).not.toHaveTextContent("Sensitive role lookup details");
    expect(screen.getByTestId("current-location")).toHaveTextContent(
      `/workflows/${workflowId}?tenantId=${tenantId}`,
    );
  });

  it("asks questions about the selected version and renders structured answers and follow-ups", async () => {
    const user = userEvent.setup();
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);

    await user.click(
      await screen.findByRole("button", { name: "Ask AI Assistant" }),
    );
    expect(
      screen.getByText(/Answers are AI-generated using the selected workflow definition only/),
    ).toBeVisible();
    expect(
      screen.getByText("Ask a question about the steps or transitions in this version."),
    ).toBeVisible();

    const questionInput = screen.getByRole("textbox", { name: "Your question" });
    await user.type(questionInput, "What does this workflow do?");
    await user.click(screen.getByRole("button", { name: "Ask assistant" }));

    expect(
      await screen.findByText(
        "The definition routes work from the start step to the end step.",
      ),
    ).toBeVisible();
    expect(screen.getByText("The workflow has a start and an end step.")).toBeVisible();
    expect(screen.getByText("Runtime history is not available.")).toBeVisible();
    expect(screen.getByText("What does this workflow do?")).toBeVisible();
    expect(screen.getByText("start", { selector: "code" })).toBeVisible();
    expect(screen.getByText("end", { selector: "code" })).toBeVisible();

    const assistantRequests = requests.filter(({ method, path }) =>
      method === "POST" &&
      path.endsWith(`/workflows/${workflowId}/ai-assistant/messages`),
    );
    expect(assistantRequests).toHaveLength(1);
    expect(assistantRequests[0].body).toEqual({
      question: "What does this workflow do?",
      versionId: publishedVersionId,
    });

    await user.type(questionInput, "Which steps are involved?");
    await user.click(screen.getByRole("button", { name: "Ask assistant" }));
    expect(
      await screen.findByText("Which steps are involved?"),
    ).toBeVisible();
    await waitFor(() => {
      expect(
        requests.filter(({ method, path }) =>
          method === "POST" &&
          path.endsWith(`/workflows/${workflowId}/ai-assistant/messages`),
        ),
      ).toHaveLength(2);
    });
  });

  it("shows a loading state and prevents duplicate assistant submissions", async () => {
    const user = userEvent.setup();
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);
    await user.click(
      await screen.findByRole("button", { name: "Ask AI Assistant" }),
    );
    await user.type(
      screen.getByRole("textbox", { name: "Your question" }),
      "Explain this version.",
    );
    responseDelay = 250;

    const askButton = screen.getByRole("button", { name: "Ask assistant" });
    await user.click(askButton);

    expect(askButton).toBeDisabled();
    expect(screen.getByText(/Thinking about version 2/)).toBeVisible();
    await waitFor(() => {
      expect(
        requests.filter(({ method, path }) =>
          method === "POST" &&
          path.endsWith(`/workflows/${workflowId}/ai-assistant/messages`),
        ),
      ).toHaveLength(1);
    });
    expect(
      await screen.findByText(
        "The definition routes work from the start step to the end step.",
      ),
    ).toBeVisible();
  });

  it("shows a sanitized assistant API failure and permits retry", async () => {
    const user = userEvent.setup();
    backend = (request) =>
      request.method === "POST" &&
      request.path.endsWith(`/workflows/${workflowId}/ai-assistant/messages`)
        ? apiError(502, "Internal provider credentials and response details")
        : defaultBackend(request);
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);
    await user.click(
      await screen.findByRole("button", { name: "Ask AI Assistant" }),
    );
    await user.type(
      screen.getByRole("textbox", { name: "Your question" }),
      "Explain the workflow.",
    );
    await user.click(screen.getByRole("button", { name: "Ask assistant" }));

    const error = await screen.findByRole("alert");
    expect(error).toHaveTextContent("workflow service is temporarily unavailable");
    expect(error).not.toHaveTextContent("Internal provider credentials");
    expect(screen.getByRole("button", { name: "Ask assistant" })).toBeEnabled();
  });

  it("shows a safe generation error and stays on the workflow page", async () => {
    const user = userEvent.setup();
    backend = (request) => {
      if (
        request.method === "POST" &&
        request.path.endsWith(`/workflows/${workflowId}/ai-drafts`)
      ) {
        return apiError(502, "Sensitive provider response details");
      }
      return defaultBackend(request);
    };
    renderWorkflows(`/workflows/${workflowId}?tenantId=${tenantId}`);

    await user.click(
      await screen.findByRole("button", { name: "Generate draft with AI" }),
    );
    const dialog = screen.getByRole("dialog", {
      name: "Generate workflow draft",
    });
    await user.type(
      within(dialog).getByRole("textbox", { name: "Describe the workflow" }),
      "Set the request status to received.",
    );
    await user.click(
      within(dialog).getByRole("button", { name: "Generate draft" }),
    );

    const error = await within(dialog).findByRole("alert");
    expect(error).toBeVisible();
    expect(error).not.toHaveTextContent("Sensitive provider response details");
    expect(screen.getByTestId("current-location")).toHaveTextContent(
      `/workflows/${workflowId}?tenantId=${tenantId}`,
    );
  });
});
