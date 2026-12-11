import { expect, test } from "@playwright/test";

const tenantId = "e67c8f19-97a7-4e15-8be8-0c69167c7948";
const user = {
  id: "22cf90d8-2819-4c08-b387-0c1107da93d8",
  displayName: "E2E Test User",
  email: "e2e-user@example.invalid",
  memberships: [
    {
      tenantId,
      tenantName: "E2E Test Workspace",
      membershipId: "c5f81745-1491-4ad0-9da2-b03d19cafb8b",
      status: "ACTIVE",
      roles: ["WORKFLOW_ADMIN"],
      permissions: ["WORKFLOW_READ", "WORKFLOW_CREATE"],
    },
  ],
};

test("restores a protected tenant route after login and redirects after session expiry", async ({ page }) => {
  let sessionExpired = false;
  let loginIncludedCsrf = false;
  const workflowTenantRequests: string[] = [];

  await page.route("**/api/v1/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname.replace(/^\/api\/v1/, "");
    const respond = (status: number, body: unknown, headers: Record<string, string> = {}) =>
      route.fulfill({
        status,
        contentType: "application/json",
        headers,
        body: JSON.stringify(body),
      });

    if (path === "/auth/me" && request.method() === "GET") {
      const hasSession = request.headers().cookie?.includes("JSESSIONID=playwright-session");
      if (!hasSession || sessionExpired) {
        await respond(401, {
          status: 401,
          code: "UNAUTHORIZED",
          detail: "Authentication is required.",
        });
        return;
      }
      await respond(200, user);
      return;
    }

    if (path === "/auth/csrf" && request.method() === "GET") {
      await respond(200, {
        headerName: "X-FlowForge-CSRF",
        token: "playwright-csrf-token",
      });
      return;
    }

    if (path === "/auth/login" && request.method() === "POST") {
      loginIncludedCsrf =
        request.headers()["x-flowforge-csrf"] === "playwright-csrf-token";
      await respond(200, user, {
        "Set-Cookie": "JSESSIONID=playwright-session; Path=/; HttpOnly; SameSite=Lax",
      });
      return;
    }

    if (path === `/tenants/${tenantId}/workflows` && request.method() === "GET") {
      workflowTenantRequests.push(path);
      await respond(200, {
        content: [],
        page: 0,
        size: 20,
        totalElements: 0,
        totalPages: 0,
      });
      return;
    }

    await respond(404, {
      status: 404,
      code: "NOT_FOUND",
      detail: "The requested resource was not found.",
    });
  });

  await page.goto(`/workflows?tenantId=${tenantId}`);
  await expect(page).toHaveURL(/\/login$/);
  await page.getByLabel("Email").fill(user.email);
  await page.getByLabel("Password").fill("test-only-password");
  await page.getByRole("button", { name: "Sign in" }).click();

  await expect(page).toHaveURL(new RegExp(`/workflows\\?tenantId=${tenantId}$`));
  await expect(page.getByText("E2E Test Workspace")).toBeVisible();
  await expect(page.getByText("No workflows yet")).toBeVisible();
  expect(loginIncludedCsrf).toBe(true);
  expect(workflowTenantRequests).toContain(`/tenants/${tenantId}/workflows`);

  sessionExpired = true;
  await page.reload();

  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByRole("heading", { name: "Welcome back" })).toBeVisible();
});
