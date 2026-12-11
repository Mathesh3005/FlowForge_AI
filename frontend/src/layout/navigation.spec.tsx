// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { MemoryRouter } from "react-router-dom";
import { AuthContext } from "../app/auth-context";
import type { CurrentUser } from "../lib/auth-api";
import { Sidebar } from "./Sidebar";

const currentUser: CurrentUser = {
  id: "user-1",
  displayName: "Example User",
  email: "example@example.test",
  memberships: [
    {
      tenantId: "tenant-1",
      tenantName: "First workspace",
      membershipId: "membership-1",
      status: "ACTIVE",
      roles: [],
      permissions: ["WORKFLOW_READ"],
    },
    {
      tenantId: "tenant-2",
      tenantName: "Second workspace",
      membershipId: "membership-2",
      status: "ACTIVE",
      roles: [],
      permissions: [
        "WORKFLOW_RUN_READ",
        "APPROVAL_TASK_READ",
        "EMPLOYEE_READ",
      ],
    },
  ],
};

describe("Sidebar navigation", () => {
  it("filters by the selected tenant permissions and preserves tenant context", () => {
    render(
      <AuthContext.Provider
        value={{
          currentUser,
          status: "authenticated",
          retry: () => undefined,
        }}
      >
        <MemoryRouter initialEntries={["/executions?tenantId=tenant-2"]}>
          <Sidebar
            mobileOpen={false}
            onClose={() => undefined}
            onNavigate={() => undefined}
          />
        </MemoryRouter>
      </AuthContext.Provider>,
    );

    expect(screen.queryByRole("link", { name: "Workflows" })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Workflow designer" })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Executions" })).toHaveAttribute(
      "href",
      "/executions?tenantId=tenant-2",
    );
    expect(screen.getByRole("link", { name: "Approvals" })).toHaveAttribute(
      "href",
      "/approvals?tenantId=tenant-2",
    );
    expect(screen.getByRole("link", { name: "Employees" })).toHaveAttribute(
      "href",
      "/employees?tenantId=tenant-2",
    );
    expect(screen.getByRole("link", { name: "Dashboard" })).toHaveAttribute(
      "href",
      "/?tenantId=tenant-2",
    );
  });
});
