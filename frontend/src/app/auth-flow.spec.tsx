// Runtime validation coverage for: session authentication and guarded routes
// @vitest-environment jsdom
import { QueryClient, QueryClientProvider, useQueryClient } from "@tanstack/react-query";
import "@testing-library/jest-dom/vitest";
import {
  cleanup,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import {
  AxiosError,
  AxiosHeaders,
  type AxiosAdapter,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from "axios";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { AuthProvider } from "./auth-provider";
import { authQueryKey } from "./auth-context";
import { RequireAuth } from "./RequireAuth";
import { ThemeProvider } from "./theme-provider";
import { Header } from "../layout/Header";
import { LoginPage } from "../pages/LoginPage";
import { RegistrationPage } from "../pages/RegistrationPage";
import { apiClient, clearCsrfToken } from "../lib/api-client";
import type { ApiErrorResponse } from "../lib/api-errors";
import type { CurrentUser } from "../lib/auth-api";

interface MockRequest {
  method: string;
  path: string;
  body: unknown;
  headers: AxiosHeaders;
  withCredentials: boolean;
}

interface MockResponse {
  status: number;
  data: unknown;
}

type MockBackend = (request: MockRequest) => MockResponse;

const requests: MockRequest[] = [];
let backendHandler: MockBackend;
const originalAdapter = apiClient.defaults.adapter;

const axiosAdapter: AxiosAdapter = async (
  config: InternalAxiosRequestConfig,
) => {
  const parsedUrl = new URL(config.url ?? "/", "http://localhost");
  const path = parsedUrl.pathname.replace(/^\/api\/v1(?=\/)/, "");
  const body: unknown =
    typeof config.data === "string" ? JSON.parse(config.data) : config.data;
  const request: MockRequest = {
    method: (config.method ?? "get").toUpperCase(),
    path,
    body,
    headers: AxiosHeaders.from(config.headers),
    withCredentials: config.withCredentials ?? false,
  };
  requests.push(request);

  const result = backendHandler(request);
  const response: AxiosResponse = {
    data: result.data,
    status: result.status,
    statusText: "",
    headers: new AxiosHeaders(),
    config,
  };
  if (config.validateStatus && !config.validateStatus(result.status)) {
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

const csrfResponse = {
  headerName: "X-FlowForge-CSRF",
  token: "csrf-test-token",
};

const currentUser: CurrentUser = {
  id: "c68d9d21-71e2-4f5c-9b82-0ad6d3a6b2a0",
  displayName: "Example User",
  email: "example@example.com",
  memberships: [],
};

function apiError(
  status: number,
  code: string,
  detail: string,
  fieldErrors: ApiErrorResponse["fieldErrors"] = [],
): ApiErrorResponse {
  return {
    status,
    code,
    detail,
    instance: "/api/v1/auth",
    correlationId: "test-correlation-id",
    fieldErrors,
  };
}

function mockBackend(handler: MockBackend) {
  backendHandler = handler;
}

function WorkspacePage({ title }: { title: string }) {
  const location = useLocation();
  return (
    <RequireAuth>
      <Header onMenuClick={() => undefined} />
      <h1>{title}</h1>
      <p data-testid="current-location">
        {location.pathname}
        {location.search}
        {location.hash}
      </p>
      <SessionRefreshControl />
    </RequireAuth>
  );
}

function SessionRefreshControl() {
  const queryClient = useQueryClient();
  return (
    <button
      onClick={() => void queryClient.invalidateQueries({ queryKey: authQueryKey })}
      type="button"
    >
      Recheck session
    </button>
  );
}

function renderAuthApp(initialEntry: string) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
      mutations: { retry: false },
    },
  });

  const view = render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={[initialEntry]}>
            <Routes>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/register" element={<RegistrationPage />} />
              <Route
                path="/"
                element={<WorkspacePage title="Dashboard workspace" />}
              />
              <Route
                path="/settings"
                element={<WorkspacePage title="Settings workspace" />}
              />
            </Routes>
          </MemoryRouter>
        </AuthProvider>
      </ThemeProvider>
    </QueryClientProvider>,
  );
  return { ...view, queryClient };
}

function unauthorizedResponse() {
  return {
    status: 401,
    data: apiError(401, "UNAUTHORIZED", "Authentication is required."),
  };
}

beforeEach(() => {
  requests.length = 0;
  clearCsrfToken();
  apiClient.defaults.adapter = axiosAdapter;
  backendHandler = () => ({
    status: 404,
    data: apiError(404, "NOT_FOUND", "Not found."),
  });
});

afterEach(() => {
  cleanup();
  apiClient.defaults.adapter = originalAdapter;
  clearCsrfToken();
});

describe("session authentication", () => {
  it("logs in with the documented body and dynamic CSRF header, then restores the requested destination", async () => {
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return unauthorizedResponse();
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        return { status: 200, data: csrfResponse };
      }
      if (request.method === "POST" && request.path === "/auth/login") {
        return { status: 200, data: currentUser };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    renderAuthApp("/settings?tab=profile#account");

    await user.type(await screen.findByLabelText("Email"), currentUser.email);
    await user.type(screen.getByLabelText("Password"), "correct-horse-battery");
    await user.click(screen.getByRole("button", { name: "Sign in" }));

    expect(await screen.findByRole("heading", { name: "Settings workspace" })).toBeVisible();
    expect(screen.getByTestId("current-location")).toHaveTextContent(
      "/settings?tab=profile#account",
    );

    const loginRequest = requests.find(
      (request) => request.method === "POST" && request.path === "/auth/login",
    );
    expect(loginRequest?.body).toEqual({
      email: currentUser.email,
      password: "correct-horse-battery",
    });
    expect(loginRequest?.headers.get(csrfResponse.headerName)).toBe(
      csrfResponse.token,
    );
    expect(loginRequest?.withCredentials).toBe(true);
  });

  it("shows a generic invalid-credentials message for a 401 response", async () => {
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return unauthorizedResponse();
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        return { status: 200, data: csrfResponse };
      }
      if (request.method === "POST" && request.path === "/auth/login") {
        return {
          status: 401,
          data: apiError(
            401,
            "INVALID_CREDENTIALS",
            "The email or password is incorrect.",
          ),
        };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    renderAuthApp("/login");
    await user.type(await screen.findByLabelText("Email"), currentUser.email);
    await user.type(screen.getByLabelText("Password"), "wrong-password");
    await user.click(screen.getByRole("button", { name: "Sign in" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "The email or password is incorrect.",
    );
  });

  it("restores an existing session from GET /auth/me", async () => {
    mockBackend((request) =>
      request.method === "GET" && request.path === "/auth/me"
        ? { status: 200, data: currentUser }
        : { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") },
    );

    renderAuthApp("/");
    expect(
      await screen.findByRole("heading", { name: "Dashboard workspace" }),
    ).toBeVisible();
    expect(
      screen.queryByRole("heading", { name: "Welcome back" }),
    ).not.toBeInTheDocument();
  });

  it("expires the protected session when a later session check returns 401", async () => {
    let sessionChecks = 0;
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        sessionChecks += 1;
        return sessionChecks === 1
          ? { status: 200, data: currentUser }
          : unauthorizedResponse();
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    const { queryClient } = renderAuthApp("/settings");
    expect(
      await screen.findByRole("heading", { name: "Settings workspace" }),
    ).toBeVisible();
    queryClient.setQueryData(["executions", "private-tenant", "detail"], {
      workflow: "private data",
    });

    await user.click(screen.getByRole("button", { name: "Recheck session" }));
    expect(await screen.findByRole("heading", { name: "Welcome back" })).toBeVisible();
    expect(sessionChecks).toBe(2);
    expect(
      queryClient.getQueryData(["executions", "private-tenant", "detail"]),
    ).toBeUndefined();
  });

  it("logs out with CSRF protection and clears the authenticated route state", async () => {
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return { status: 200, data: currentUser };
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        return { status: 200, data: csrfResponse };
      }
      if (request.method === "POST" && request.path === "/auth/logout") {
        return { status: 204, data: null };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    const { queryClient } = renderAuthApp("/");
    await screen.findByRole("heading", { name: "Dashboard workspace" });
    queryClient.setQueryData(["workflows", "private-tenant"], {
      workflow: "private data",
    });
    const privateMutation = queryClient.getMutationCache().build(queryClient, {
      mutationKey: ["workflows", "private-tenant", "create"],
      mutationFn: async (variables: { tenantId: string }) => variables.tenantId,
    });
    await privateMutation.execute({ tenantId: "private-tenant" });
    await user.click(screen.getByRole("button", { name: /Example User/ }));
    await user.click(await screen.findByRole("menuitem", { name: "Sign out" }));

    expect(await screen.findByRole("heading", { name: "Welcome back" })).toBeVisible();
    const logoutRequest = requests.find(
      (request) =>
        request.method === "POST" && request.path === "/auth/logout",
    );
    expect(logoutRequest?.headers.get(csrfResponse.headerName)).toBe(
      csrfResponse.token,
    );
    expect(queryClient.getQueryData(["workflows", "private-tenant"])).toBeUndefined();
    expect(queryClient.getMutationCache().getAll()).toHaveLength(0);
  });

  it("rejects a CSRF failure without retrying and refreshes the token on the next attempt", async () => {
    let tokenRequests = 0;
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return unauthorizedResponse();
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        tokenRequests += 1;
        return {
          status: 200,
          data: { ...csrfResponse, token: `csrf-token-${tokenRequests}` },
        };
      }
      if (request.method === "POST" && request.path === "/auth/login") {
        return {
          status: 403,
          data: apiError(403, "FORBIDDEN", "You are not allowed to perform this action."),
        };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    renderAuthApp("/login");
    await user.type(await screen.findByLabelText("Email"), currentUser.email);
    await user.type(screen.getByLabelText("Password"), "correct-horse-battery");
    await user.click(screen.getByRole("button", { name: "Sign in" }));

    expect(
      await screen.findByText(
        "The security token was rejected. Refresh the page and try again.",
      ),
    ).toBeVisible();
    expect(
      requests.filter(
        (request) => request.method === "POST" && request.path === "/auth/login",
      ),
    ).toHaveLength(1);

    await user.clear(screen.getByLabelText("Password"));
    await user.type(screen.getByLabelText("Password"), "correct-horse-battery");
    await user.click(screen.getByRole("button", { name: "Sign in" }));
    await waitFor(() => expect(tokenRequests).toBe(2));
  });

  it("prevents authenticated users from staying on the login route", async () => {
    mockBackend((request) =>
      request.method === "GET" && request.path === "/auth/me"
        ? { status: 200, data: currentUser }
        : { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") },
    );

    renderAuthApp("/login");
    expect(
      await screen.findByRole("heading", { name: "Dashboard workspace" }),
    ).toBeVisible();
    expect(
      screen.queryByRole("heading", { name: "Welcome back" }),
    ).not.toBeInTheDocument();
  });

  it("displays backend validation errors for login fields", async () => {
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return unauthorizedResponse();
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        return { status: 200, data: csrfResponse };
      }
      if (request.method === "POST" && request.path === "/auth/login") {
        return {
          status: 400,
          data: apiError(400, "VALIDATION_ERROR", "One or more fields are invalid.", [
            {
              field: "email",
              code: "INVALID_EMAIL",
              message: "Email must be valid.",
            },
          ]),
        };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    renderAuthApp("/login");
    await user.type(await screen.findByLabelText("Email"), currentUser.email);
    await user.type(screen.getByLabelText("Password"), "valid-password");
    await user.click(screen.getByRole("button", { name: "Sign in" }));

    expect(await screen.findByText("Email must be valid.")).toBeVisible();
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "One or more fields are invalid.",
    );
  });
});

describe("registration", () => {
  it("matches the backend validation rules before sending a request", async () => {
    mockBackend((request) =>
      request.method === "GET" && request.path === "/auth/me"
        ? unauthorizedResponse()
        : { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") },
    );

    const user = userEvent.setup();
    renderAuthApp("/register");
    await user.click(
      await screen.findByRole("button", { name: "Create account" }),
    );

    expect(await screen.findByText("Display name is required.")).toBeVisible();
    expect(screen.getByText("Email is required.")).toBeVisible();
    expect(screen.getByText("Password is required.")).toBeVisible();
    expect(
      requests.some(
        (request) =>
          request.method === "POST" && request.path === "/auth/register",
      ),
    ).toBe(false);
  });

  it("shows the backend response when registration is disabled", async () => {
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return unauthorizedResponse();
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        return { status: 200, data: csrfResponse };
      }
      if (request.method === "POST" && request.path === "/auth/register") {
        return {
          status: 403,
          data: apiError(403, "REGISTRATION_DISABLED", "Registration is not available."),
        };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    renderAuthApp("/register");
    await user.type(await screen.findByLabelText("Display name"), "Example User");
    await user.type(screen.getByLabelText("Email"), currentUser.email);
    await user.type(screen.getByLabelText("Password"), "correct-horse-battery");
    await user.click(screen.getByRole("button", { name: "Create account" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Registration is not available.",
    );
  });

  it("requires email verification after registration without signing in", async () => {
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return unauthorizedResponse();
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        return { status: 200, data: csrfResponse };
      }
      if (request.method === "POST" && request.path === "/auth/register") {
        return {
          status: 201,
          data: {
            userId: currentUser.id,
            email: currentUser.email,
            status: "PENDING_VERIFICATION",
          },
        };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    renderAuthApp("/register");
    await user.type(await screen.findByLabelText("Display name"), "Example User");
    await user.type(screen.getByLabelText("Email"), currentUser.email);
    await user.type(screen.getByLabelText("Password"), "correct-horse-battery");
    await user.click(screen.getByRole("button", { name: "Create account" }));

    expect(await screen.findByRole("heading", { name: "Check your email" })).toBeVisible();
    const registrationRequest = requests.find(
      (request) =>
        request.method === "POST" && request.path === "/auth/register",
    );
    expect(registrationRequest?.body).toEqual({
      displayName: "Example User",
      email: currentUser.email,
      password: "correct-horse-battery",
    });
    expect(registrationRequest?.headers.get(csrfResponse.headerName)).toBe(
      csrfResponse.token,
    );
    expect(requests.some((request) => request.path === "/auth/login")).toBe(false);
  });

  it("shows the backend's generic conflict message", async () => {
    mockBackend((request) => {
      if (request.method === "GET" && request.path === "/auth/me") {
        return unauthorizedResponse();
      }
      if (request.method === "GET" && request.path === "/auth/csrf") {
        return { status: 200, data: csrfResponse };
      }
      if (request.method === "POST" && request.path === "/auth/register") {
        return {
          status: 409,
          data: apiError(
            409,
            "REGISTRATION_FAILED",
            "Unable to register with these details.",
          ),
        };
      }
      return { status: 404, data: apiError(404, "NOT_FOUND", "Not found.") };
    });

    const user = userEvent.setup();
    renderAuthApp("/register");
    await user.type(await screen.findByLabelText("Display name"), "Example User");
    await user.type(screen.getByLabelText("Email"), currentUser.email);
    await user.type(screen.getByLabelText("Password"), "correct-horse-battery");
    await user.click(screen.getByRole("button", { name: "Create account" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Unable to register with these details.",
    );
  });
});
