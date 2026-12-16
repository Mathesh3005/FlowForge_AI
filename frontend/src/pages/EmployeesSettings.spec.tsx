// @vitest-environment jsdom

import axios, {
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
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import { AuthContext } from "../app/auth-context";
import { ThemeContext } from "../app/theme";
import type { CurrentUser, MembershipSummary } from "../lib/auth-api";
import { apiClient, clearCsrfToken } from "../lib/api-client";
import type { EmployeeRecord } from "../lib/employee-api";
import type { MembershipRecord } from "../lib/membership-api";
import { EmployeesPage } from "./EmployeesPage";
import { SettingsPage } from "./SettingsPage";

const tenantId = "37f640b8-7976-489c-a504-38bc34f77954";
const employeeMembershipId = "member-employee";
const employeeId = "employee-1";
const allPermissions = [
  "EMPLOYEE_READ",
  "EMPLOYEE_CREATE",
  "EMPLOYEE_UPDATE",
  "EMPLOYEE_STATUS_MANAGE",
  "MEMBERSHIP_READ",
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

type MockResponder = (request: MockRequest) => MockResponse;

const employee: EmployeeRecord = {
  id: employeeId,
  tenantId,
  membershipId: employeeMembershipId,
  employeeNumber: "E-100",
  department: "Operations",
  jobTitle: "Coordinator",
  managerEmployeeId: null,
  employmentStatus: "ACTIVE",
  startDate: "2025-01-15",
  createdAt: "2025-01-10T10:00:00Z",
  updatedAt: "2025-01-10T10:00:00Z",
};

const employeeMembership: MembershipRecord = {
  id: employeeMembershipId,
  tenantId,
  userId: "user-employee",
  email: "riley@example.test",
  displayName: "Riley Chen",
  status: "ACTIVE",
  joinedAt: "2025-01-10T10:00:00Z",
  roles: ["WORKFLOW_EDITOR"],
  createdAt: "2025-01-10T10:00:00Z",
  updatedAt: "2025-01-10T10:00:00Z",
};

function page<T>(content: T[], totalElements: number, size = 20) {
  return {
    content,
    page: 0,
    size,
    totalElements,
    totalPages: totalElements === 0 ? 0 : Math.ceil(totalElements / size),
  };
}

function authMembership(
  permissions = allPermissions,
  id = tenantId,
  name = "Northwind",
): MembershipSummary {
  return {
    tenantId: id,
    tenantName: name,
    membershipId: "member-current-user",
    status: "ACTIVE",
    roles: ["WORKSPACE_ADMIN"],
    permissions,
  };
}

function currentUser(memberships = [authMembership()]): CurrentUser {
  return {
    id: "user-current",
    displayName: "Taylor Morgan",
    email: "taylor@example.test",
    memberships,
  };
}

function apiError(status: number): MockResponse {
  return {
    status,
    data: {
      status,
      code: status === 403 ? "FORBIDDEN" : "INTERNAL_ERROR",
      detail: "Internal server diagnostic",
      instance: "/api/v1/tenants",
      correlationId: "employee-test-correlation",
      fieldErrors: [],
    },
  };
}

let employees = [employee];
let responder: MockResponder;
let requests: MockRequest[] = [];
let originalAdapter: typeof apiClient.defaults.adapter;

function defaultResponder(request: MockRequest): MockResponse {
  if (request.path.endsWith("/auth/csrf")) {
    return { status: 200, data: { headerName: "X-CSRF-TOKEN", token: "test-token" } };
  }
  if (request.path.endsWith("/employees")) {
    if (request.method === "GET") {
      let result = employees;
      const search = request.params.get("search")?.toLowerCase();
      const department = request.params.get("department");
      const status = request.params.get("status");
      if (search) {
        result = result.filter((item) =>
          [item.employeeNumber, item.department, item.jobTitle]
            .some((value) => value?.toLowerCase().includes(search)),
        );
      }
      if (department) result = result.filter((item) => item.department === department);
      if (status) result = result.filter((item) => item.employmentStatus === status);
      return { status: 200, data: page(result, result.length, Number(request.params.get("size")) || 20) };
    }
    if (request.method === "POST") {
      const payload = request.body as Record<string, unknown>;
      const created: EmployeeRecord = {
        ...employee,
        ...payload,
        id: "employee-created",
        tenantId,
      } as EmployeeRecord;
      employees = [...employees, created];
      return { status: 201, data: created };
    }
  }
  if (request.path.endsWith(`/employees/${employeeId}`) && request.method === "PUT") {
    const updated = { ...employee, ...(request.body as Partial<EmployeeRecord>) };
    employees = employees.map((item) => (item.id === employeeId ? updated : item));
    return { status: 200, data: updated };
  }
  if (request.path.endsWith(`/employees/${employeeId}/status`) && request.method === "PATCH") {
    const status = (request.body as { status: EmployeeRecord["employmentStatus"] }).status;
    const updated = { ...employee, employmentStatus: status };
    employees = employees.map((item) => (item.id === employeeId ? updated : item));
    return { status: 200, data: updated };
  }
  if (request.path.endsWith("/memberships")) {
    return { status: 200, data: page([employeeMembership], 1, 100) };
  }
  if (request.path.endsWith(`/memberships/${employeeMembershipId}`)) {
    return { status: 200, data: employeeMembership };
  }
  return apiError(404);
}

const testAdapter: AxiosAdapter = async (config) => {
  const url = new URL(config.url ?? "/", "http://localhost");
  const params = new URLSearchParams(url.search);
  if (config.params instanceof URLSearchParams) {
    config.params.forEach((value, key) => params.set(key, value));
  } else if (typeof config.params === "object" && config.params !== null) {
    for (const [key, value] of Object.entries(config.params as Record<string, unknown>)) {
      if (value !== undefined && value !== null) params.set(key, String(value));
    }
  }
  let body: unknown;
  if (typeof config.data === "string" && config.data.length > 0) {
    body = JSON.parse(config.data);
  }
  const request = {
    method: (config.method ?? "get").toUpperCase(),
    path: url.pathname,
    params,
    body,
  };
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
    throw new axios.AxiosError("Request failed", undefined, config, undefined, response);
  }
  return response;
};

function renderEmployees(memberships = [authMembership()]) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <AuthContext.Provider
        value={{ currentUser: currentUser(memberships), status: "authenticated", retry: () => undefined }}
      >
        <MemoryRouter>
          <EmployeesPage />
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  HTMLDialogElement.prototype.showModal = function showModal() {
    this.setAttribute("open", "");
  };
  HTMLDialogElement.prototype.close = function close() {
    this.removeAttribute("open");
    this.dispatchEvent(new Event("close"));
  };
  employees = [employee];
  responder = defaultResponder;
  requests = [];
  originalAdapter = apiClient.defaults.adapter;
  apiClient.defaults.adapter = testAdapter;
  clearCsrfToken();
});

afterEach(() => {
  cleanup();
  apiClient.defaults.adapter = originalAdapter;
  clearCsrfToken();
});

describe("EmployeesPage", () => {
  it("loads tenant-scoped employee and membership data and applies supported filters", async () => {
    const user = userEvent.setup();
    renderEmployees();

    expect(await screen.findAllByText("Riley Chen")).toHaveLength(2);
    expect(screen.getAllByText("WORKFLOW_EDITOR")).toHaveLength(2);
    expect(screen.getAllByText("Operations")).toHaveLength(2);

    await user.type(screen.getByLabelText("Search"), "E-100");
    const filterForm = within(screen.getByRole("form", { name: "Filter employees" }));
    await user.selectOptions(filterForm.getByLabelText("Employment status"), "ACTIVE");
    await user.click(screen.getByRole("button", { name: "Apply filters" }));

    await waitFor(() => {
      expect(requests.some((request) =>
        request.path.includes(`/tenants/${tenantId}/employees`) &&
        request.params.get("search") === "E-100" &&
        request.params.get("status") === "ACTIVE" &&
        request.params.get("size") === "20",
      )).toBe(true);
    });
    expect(requests.filter((request) => request.path.endsWith("/memberships"))).toHaveLength(1);
    expect(requests.every((request) => !request.path.includes("/tenants/other-tenant/"))).toBe(true);
  });

  it("uses backend pagination parameters", async () => {
    const user = userEvent.setup();
    responder = (request) => {
      if (request.path.endsWith("/employees") && request.method === "GET") {
        const pageNumber = Number(request.params.get("page") ?? 0);
        const record = pageNumber === 0
          ? employee
          : { ...employee, id: "employee-2", employeeNumber: "E-200" };
        return { status: 200, data: page([record], 21, 20) };
      }
      return defaultResponder(request);
    };
    renderEmployees();

    expect(await screen.findAllByText("Employee no. E-100")).toHaveLength(2);
    await user.click(screen.getByRole("button", { name: "Next" }));

    expect(await screen.findAllByText("Employee no. E-200")).toHaveLength(2);
    expect(requests.some(
      (request) =>
        request.path.endsWith("/employees") &&
        request.params.get("page") === "1" &&
        request.params.get("size") === "20",
    )).toBe(true);
  });

  it("keeps employee membership enrichment and actions permission-filtered", async () => {
    renderEmployees([authMembership(["EMPLOYEE_READ"], tenantId)]);

    expect(await screen.findAllByText("Details restricted")).toHaveLength(2);
    expect(requests.some((request) => request.path.endsWith("/memberships"))).toBe(false);
    expect(screen.queryByRole("button", { name: "Add employee" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Edit E-100" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Change status for E-100" })).not.toBeInTheDocument();
  });

  it("shows a useful empty state and keeps creation permission-aware", async () => {
    employees = [];
    renderEmployees();

    expect(await screen.findByText("No employees yet")).toBeVisible();
    expect(screen.getAllByRole("button", { name: "Add employee" })).toHaveLength(2);
    expect(screen.getByText("Create an employee record to begin organizing your workspace directory.")).toBeVisible();
  });

  it("shows a sanitized retry state when the employee service fails", async () => {
    responder = (request) =>
      request.path.endsWith("/employees") ? apiError(500) : defaultResponder(request);
    renderEmployees();

    expect(await screen.findByText("Employee directory unavailable")).toBeVisible();
    expect(screen.getByText("The employee service is temporarily unavailable. Try again shortly.")).toBeVisible();
    expect(screen.queryByText("Internal server diagnostic")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeVisible();
  });

  it("creates an employee using only the supported request fields", async () => {
    const user = userEvent.setup();
    renderEmployees();
    expect(await screen.findAllByText("Riley Chen")).toHaveLength(2);
    await user.click(screen.getByRole("button", { name: "Add employee" }));

    const dialog = within(screen.getByRole("dialog", { name: "Add employee" }));
    await user.type(dialog.getByLabelText("Workspace membership ID"), employeeMembershipId);
    await user.type(dialog.getByLabelText("Employee number"), "E-101");
    await user.type(dialog.getByLabelText("Department"), "Finance");
    await user.click(dialog.getByRole("button", { name: "Create employee" }));

    expect(await screen.findAllByText("Employee no. E-101")).toHaveLength(2);
    const createRequest = requests.find(
      (request) => request.method === "POST" && request.path.endsWith("/employees"),
    );
    expect(createRequest?.path).toContain(`/tenants/${tenantId}/employees`);
    expect(createRequest?.body).toEqual({
      membershipId: employeeMembershipId,
      employeeNumber: "E-101",
      department: "Finance",
      jobTitle: null,
      managerEmployeeId: null,
      startDate: null,
    });
  });

  it("updates employee details without sending the immutable membership ID", async () => {
    const user = userEvent.setup();
    renderEmployees();
    expect(await screen.findAllByText("Riley Chen")).toHaveLength(2);
    const employeeCard = within(screen.getByRole("article", { name: "Employee E-100" }));
    await user.click(employeeCard.getByRole("button", { name: "Edit E-100" }));

    const dialog = within(screen.getByRole("dialog", { name: "Edit employee" }));
    const employeeNumberInput = dialog.getByLabelText("Employee number");
    await user.clear(employeeNumberInput);
    await user.type(employeeNumberInput, "E-102");
    await user.click(dialog.getByRole("button", { name: "Save changes" }));

    expect(await screen.findAllByText("Employee no. E-102")).toHaveLength(2);
    const updateRequest = requests.find(
      (request) => request.method === "PUT" && request.path.endsWith(`/employees/${employeeId}`),
    );
    expect(updateRequest?.body).toEqual({
      employeeNumber: "E-102",
      department: "Operations",
      jobTitle: "Coordinator",
      managerEmployeeId: null,
      startDate: "2025-01-15",
    });
  });

  it("changes employment status only when the membership has status permission", async () => {
    const user = userEvent.setup();
    renderEmployees();
    expect(await screen.findAllByText("Riley Chen")).toHaveLength(2);
    const employeeCard = within(screen.getByRole("article", { name: "Employee E-100" }));
    await user.click(employeeCard.getByRole("button", { name: "Change status for E-100" }));

    const dialog = screen.getByRole("dialog", { name: "Change employment status" });
    await user.selectOptions(within(dialog).getByLabelText("Employment status"), "INACTIVE");
    await user.click(within(dialog).getByRole("button", { name: "Update status" }));

    const employeeRow = screen.getByRole("row", { name: /E-100/ });
    expect(await within(employeeRow).findByText("Inactive")).toBeVisible();
    expect(employeeCard.getByText("Inactive")).toBeVisible();
    expect(requests.some(
      (request) =>
        request.method === "PATCH" &&
        request.path.endsWith(`/employees/${employeeId}/status`) &&
        (request.body as { status?: string }).status === "INACTIVE",
    )).toBe(true);
  });
});

describe("SettingsPage", () => {
  it("shows read-only account, workspace membership, and the existing theme control", async () => {
    const user = userEvent.setup();
    const toggleTheme = vi.fn();
    render(
      <AuthContext.Provider
        value={{ currentUser: currentUser(), status: "authenticated", retry: () => undefined }}
      >
        <ThemeContext.Provider value={{ theme: "dark", toggleTheme }}>
          <SettingsPage />
        </ThemeContext.Provider>
      </AuthContext.Provider>,
    );

    expect(screen.getByText("Taylor Morgan")).toBeVisible();
    expect(screen.getByText("taylor@example.test")).toBeVisible();
    expect(screen.getByText("Northwind")).toBeVisible();
    expect(screen.getByText("WORKSPACE_ADMIN")).toBeVisible();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Switch to light theme" }));
    expect(toggleTheme).toHaveBeenCalledOnce();
  });
});
