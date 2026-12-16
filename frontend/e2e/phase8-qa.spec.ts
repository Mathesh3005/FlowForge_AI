import { randomUUID } from "node:crypto";
import { mkdir, writeFile } from "node:fs/promises";
import { expect, test } from "@playwright/test";

const apiOrigin = process.env.E2E_API_ORIGIN;
const email = process.env.E2E_TEST_EMAIL;
const password = process.env.E2E_TEST_PASSWORD;
const artifactDirectory = "test-results/phase8-qa";

test("Phase 8 responsive and functional browser QA", async ({ page }) => {
  test.setTimeout(180_000);
  if (!apiOrigin || !email || !password) {
    throw new Error("The isolated live E2E stack must provide test credentials and an API origin.");
  }

  await mkdir(artifactDirectory, { recursive: true });
  const screenshots: string[] = [];
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  const failedRequests: string[] = [];
  const apiErrorResponses: string[] = [];

  page.on("console", (message) => {
    if (message.type() === "error") consoleErrors.push(message.text());
  });
  page.on("pageerror", (error) => pageErrors.push(error.message));
  page.on("requestfailed", (request) => {
    const url = new URL(request.url());
    failedRequests.push(`${request.method()} ${url.pathname}: ${request.failure()?.errorText ?? "failed"}`);
  });
  page.on("response", (response) => {
    const url = new URL(response.url());
    if (url.pathname.startsWith("/api/") && response.status() >= 400) {
      apiErrorResponses.push(`${response.request().method()} ${url.pathname} ${response.status()}`);
    }
  });

  async function capture(name: string) {
    const path = `${artifactDirectory}/${name}.png`;
    await page.screenshot({ path, fullPage: true, animations: "disabled" });
    screenshots.push(path);
  }

  async function expectNoHorizontalOverflow() {
    await page.waitForTimeout(250);
    const dimensions = await page.evaluate(() => ({
      clientWidth: document.documentElement.clientWidth,
      scrollWidth: document.documentElement.scrollWidth,
    }));
    expect(dimensions.scrollWidth, `horizontal overflow at ${dimensions.clientWidth}px`).toBeLessThanOrEqual(
      dimensions.clientWidth,
    );
  }

  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.goto("/login");
  await expect(page.getByRole("heading", { name: "Welcome back" })).toBeVisible();
  await capture("login-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("login-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("login-mobile");
  await page.goto("/register");
  await expect(page.getByRole("heading").first()).toBeVisible();
  await capture("registration-mobile");
  await page.goto("/login");

  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password").fill(password);
  const loginResponsePromise = page.waitForResponse((response) =>
    new URL(response.url()).pathname.endsWith("/api/v1/auth/login"),
  );
  await page.getByRole("button", { name: "Sign in" }).click();
  expect((await loginResponsePromise).status()).toBe(200);
  await expect(page.locator("main h1").first()).toBeVisible();
  await page.setViewportSize({ width: 1440, height: 1000 });
  await capture("dashboard-after-login");

  const csrfResponse = await page.request.get(`${apiOrigin}/api/v1/auth/csrf`);
  expect(csrfResponse.ok()).toBeTruthy();
  const csrf = (await csrfResponse.json()) as { headerName: string; token: string };
  async function createTenant(name: string) {
    const response = await page.request.post(`${apiOrigin}/api/v1/tenants`, {
      headers: { [csrf.headerName]: csrf.token },
      data: { name, slug: `phase8-${randomUUID().replaceAll("-", "")}` },
    });
    expect(response.status()).toBe(201);
    return (await response.json()) as { id: string };
  }

  const firstTenantName = `Phase 8 Workspace ${randomUUID().slice(0, 6)}`;
  const secondTenantName = `Phase 8 Alternate ${randomUUID().slice(0, 6)}`;
  const firstTenant = await createTenant(firstTenantName);
  const secondTenant = await createTenant(secondTenantName);
  await page.reload();
  await page.goto(`/?tenantId=${firstTenant.id}`);
  await expect(
    page.locator("header p").filter({ hasText: firstTenantName }),
  ).toBeVisible();
  const workspaceSelect = page.getByLabel("Workspace", { exact: true });
  await expect(workspaceSelect).toBeVisible();
  await workspaceSelect.selectOption(secondTenant.id);
  await expect(page).toHaveURL(new RegExp(`tenantId=${secondTenant.id}`));
  await workspaceSelect.selectOption(firstTenant.id);
  await expect(page).toHaveURL(new RegExp(`tenantId=${firstTenant.id}`));
  await expect(
    page.getByRole("navigation", { name: "Main navigation" }).getByRole("link", {
      name: "Employees",
    }),
  ).toBeVisible();

  await page.setViewportSize({ width: 1440, height: 1000 });
  await expectNoHorizontalOverflow();
  await capture("dashboard-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("dashboard-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("dashboard-mobile");
  await page.getByRole("button", { name: "Open navigation" }).click();
  await expect(page.getByRole("navigation", { name: "Main navigation" })).toBeVisible();
  await capture("mobile-navigation-open");
  await page
    .locator("#app-navigation")
    .getByRole("button", { name: "Close navigation" })
    .click();

  const tenantQuery = `?tenantId=${firstTenant.id}`;
  await page.goto(`/workflows${tenantQuery}`);
  await expect(
    page.getByRole("heading", { name: "Design and manage workflows", exact: true }),
  ).toBeVisible();
  await page.setViewportSize({ width: 1440, height: 1000 });
  await capture("workflow-list-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("workflow-list-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("workflow-list-mobile");

  await page.getByRole("button", { name: /create workflow/i }).first().click();
  const createDialog = page.getByRole("dialog");
  await createDialog.getByRole("button", { name: /create workflow/i }).click();
  await expect(createDialog.getByText("Enter a workflow name.")).toBeVisible();
  await capture("workflow-create-validation-mobile");
  const workflowName = `Phase 8 QA ${randomUUID().slice(0, 6)}`;
  await createDialog.getByLabel("Workflow name").fill(workflowName);
  await createDialog.getByLabel("Description").fill("Temporary isolated browser QA workflow.");
  await page.setViewportSize({ width: 1440, height: 1000 });
  const createWorkflowResponsePromise = page.waitForResponse((response) =>
    response.request().method() === "POST"
    && new URL(response.url()).pathname === `/api/v1/tenants/${firstTenant.id}/workflows`,
  );
  await createDialog.getByRole("button", { name: /create workflow/i }).click();
  const createWorkflowResponse = await createWorkflowResponsePromise;
  expect(createWorkflowResponse.status()).toBe(201);
  const createdWorkflow = (await createWorkflowResponse.json()) as { id: string };
  const workflowId = createdWorkflow.id;
  await expect(page).toHaveURL(new RegExp(`/workflows/${workflowId}`));
  await expect(page.getByRole("heading", { name: workflowName })).toBeVisible();
  await capture("workflow-created-details");

  await page.getByRole("button", { name: "Edit details" }).click();
  const editDialog = page.getByRole("dialog");
  const editedWorkflowName = `${workflowName} edited`;
  await editDialog.getByLabel("Workflow name").fill(editedWorkflowName);
  await editDialog.getByRole("button", { name: "Save details" }).click();
  await expect(page.getByRole("heading", { name: editedWorkflowName })).toBeVisible();

  const workflowUrl = `${apiOrigin}/api/v1/tenants/${firstTenant.id}/workflows/${workflowId}`;
  const workflowResponse = await page.request.get(workflowUrl);
  expect(workflowResponse.ok()).toBeTruthy();
  const workflow = (await workflowResponse.json()) as {
    versions: Array<{ id: string; versionNumber: number }>;
  };
  const currentVersion = workflow.versions.at(-1);
  expect(currentVersion).toBeTruthy();
  const approvalDefinition = {
    triggerType: "MANUAL",
    inputSchema: {
      type: "object",
      properties: { name: { type: "string" } },
      required: ["name"],
      additionalProperties: false,
    },
    definitionMetadata: {},
    steps: [
      { stepKey: "start", name: "start", type: "START", configuration: {} },
      {
        stepKey: "approval",
        name: "approval",
        type: "APPROVAL",
        configuration: {
          assigneeStrategy: "ROLE",
          roleCode: "TENANT_ADMIN",
          selfApprovalAllowed: true,
        },
      },
      { stepKey: "end", name: "end", type: "END", configuration: {} },
    ],
    transitions: [
      { sourceStepKey: "start", targetStepKey: "approval", priority: 0 },
      { sourceStepKey: "approval", targetStepKey: "end", priority: 0 },
    ],
  };
  const definitionResponse = await page.request.put(
    `${workflowUrl}/versions/${currentVersion!.id}/definition`,
    { headers: { [csrf.headerName]: csrf.token }, data: approvalDefinition },
  );
  expect(definitionResponse.ok()).toBeTruthy();

  await page.goto(
    `/workflows/${workflowId}/versions/${currentVersion!.id}/designer${tenantQuery}`,
  );
  await expect(page.locator("main h1").first()).toBeVisible();
  await capture("workflow-canvas-desktop");
  await page.goto(`/workflows/${workflowId}${tenantQuery}`);
  await expect(page.getByRole("button", { name: "Publish version" })).toBeVisible();
  await capture("workflow-details-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("workflow-details-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("workflow-details-mobile");
  await page.getByRole("button", { name: "Publish version" }).click();
  await expect(page.getByRole("dialog")).toBeVisible();
  await capture("workflow-publish-confirmation");
  await page.getByRole("button", { name: "Validate and publish" }).click();
  await expect(page.getByText("PUBLISHED", { exact: true }).first()).toBeVisible();

  async function createInstance(name: string) {
    const response = await page.request.post(
      `${apiOrigin}/api/v1/tenants/${firstTenant.id}/workflow-instances`,
      {
        headers: {
          [csrf.headerName]: csrf.token,
          "Idempotency-Key": `phase8-${randomUUID()}`,
        },
        data: { workflowId, inputData: { name } },
      },
    );
    expect(response.status()).toBe(201);
    return (await response.json()) as { id: string };
  }

  async function waitForApproval(instanceId: string) {
    let task: { id: string; workflowInstanceId: string; status: string } | undefined;
    await expect.poll(async () => {
      const response = await page.request.get(
        `${apiOrigin}/api/v1/tenants/${firstTenant.id}/approval-tasks?page=0&size=20`,
      );
      if (!response.ok()) return "unavailable";
      const body = (await response.json()) as {
        content: Array<{ id: string; workflowInstanceId: string; status: string }>;
      };
      task = body.content.find((candidate) => candidate.workflowInstanceId === instanceId);
      return task?.status ?? "waiting";
    }, { timeout: 30_000 }).toBe("PENDING");
    return task!;
  }

  const rejectedInstance = await createInstance("Reject flow");
  const rejectedTask = await waitForApproval(rejectedInstance.id);
  await page.goto(`/approvals${tenantQuery}`);
  await expect(page.getByRole("heading", { name: "Approval inbox" })).toBeVisible();
  await page.setViewportSize({ width: 1440, height: 1000 });
  await capture("approval-inbox-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("approval-inbox-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("approval-inbox-mobile");
  await page.goto(`/approvals/${rejectedTask.id}${tenantQuery}`);
  await expect(page.getByRole("heading", { name: "Approval details" })).toBeVisible();
  await capture("approval-details-pending");
  await page.getByRole("button", { name: "Reject", exact: true }).click();
  await page.getByRole("button", { name: "Confirm rejection" }).click();
  await expect(page.getByText("Rejected", { exact: true }).first()).toBeVisible();

  const approvedInstance = await createInstance("Approve flow");
  const approvedTask = await waitForApproval(approvedInstance.id);
  await page.goto(`/approvals/${approvedTask.id}${tenantQuery}`);
  await expect(page.getByRole("heading", { name: "Approval details" })).toBeVisible();
  await page.getByRole("button", { name: "Approve", exact: true }).click();
  await page.getByRole("button", { name: "Confirm approval" }).click();
  await expect(page.getByText("Approved", { exact: true }).first()).toBeVisible();

  await page.goto(`/executions${tenantQuery}`);
  await expect(page.locator("main h1").first()).toBeVisible();
  await page.setViewportSize({ width: 1440, height: 1000 });
  await capture("execution-history-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("execution-history-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("execution-history-mobile");
  await page.goto(`/executions/${approvedInstance.id}${tenantQuery}`);
  await expect(page.locator("main h1").first()).toBeVisible();
  await capture("execution-details");

  await page.goto(`/employees${tenantQuery}`);
  await expect(
    page.getByRole("heading", { name: "Employees", exact: true }),
  ).toBeVisible();
  await page.setViewportSize({ width: 1440, height: 1000 });
  await capture("employee-management-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("employee-management-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("employee-management-mobile");
  await page.setViewportSize({ width: 1440, height: 1000 });
  const membershipResponse = await page.request.get(
    `${apiOrigin}/api/v1/tenants/${firstTenant.id}/memberships?page=0&size=100`,
  );
  expect(membershipResponse.ok()).toBeTruthy();
  const membershipPage = (await membershipResponse.json()) as {
    content: Array<{ id: string }>;
  };
  expect(membershipPage.content.length).toBeGreaterThan(0);
  const employeeNumber = `P8-${randomUUID().slice(0, 8)}`;
  await page.getByRole("button", { name: "Add employee" }).first().click();
  const createEmployeeDialog = page.getByRole("dialog", { name: "Add employee" });
  await createEmployeeDialog
    .getByLabel("Workspace membership ID")
    .fill(membershipPage.content[0].id);
  await createEmployeeDialog.getByLabel("Employee number").fill(employeeNumber);
  await createEmployeeDialog.getByLabel("Department").fill("Quality Assurance");
  await createEmployeeDialog.getByLabel("Job title").fill("QA Analyst");
  const createEmployeeResponsePromise = page.waitForResponse(
    (response) =>
      response.request().method() === "POST"
      && new URL(response.url()).pathname
        === `/api/v1/tenants/${firstTenant.id}/employees`,
  );
  await createEmployeeDialog
    .getByRole("button", { name: "Create employee" })
    .click();
  const createEmployeeResponse = await createEmployeeResponsePromise;
  expect(createEmployeeResponse.status()).toBe(201);
  const employee = (await createEmployeeResponse.json()) as { id: string };
  let employeeRow = page.getByRole("row").filter({ hasText: employeeNumber });
  await expect(employeeRow).toContainText("QA Analyst");
  await employeeRow.getByRole("button", { name: `Edit ${employeeNumber}` }).click();
  const editEmployeeDialog = page.getByRole("dialog", { name: "Edit employee" });
  await editEmployeeDialog
    .getByLabel("Job title")
    .fill("Senior QA Analyst");
  const updateEmployeeResponsePromise = page.waitForResponse(
    (response) =>
      response.request().method() === "PUT"
      && new URL(response.url()).pathname
        === `/api/v1/tenants/${firstTenant.id}/employees/${employee.id}`,
  );
  await editEmployeeDialog.getByRole("button", { name: "Save changes" }).click();
  expect((await updateEmployeeResponsePromise).ok()).toBeTruthy();
  employeeRow = page.getByRole("row").filter({ hasText: employeeNumber });
  await expect(employeeRow).toContainText("Senior QA Analyst");
  await employeeRow
    .getByRole("button", { name: `Change status for ${employeeNumber}` })
    .click();
  const statusDialog = page.getByRole("dialog", { name: "Change employment status" });
  await statusDialog
    .getByLabel("Employment status")
    .selectOption("ON_LEAVE");
  const statusResponsePromise = page.waitForResponse(
    (response) =>
      response.request().method() === "PATCH"
      && new URL(response.url()).pathname
        === `/api/v1/tenants/${firstTenant.id}/employees/${employee.id}/status`,
  );
  await statusDialog.getByRole("button", { name: "Update status" }).click();
  expect((await statusResponsePromise).ok()).toBeTruthy();
  employeeRow = page.getByRole("row").filter({ hasText: employeeNumber });
  await expect(employeeRow).toContainText("On leave");
  await capture("employee-management-populated-desktop");
  await page.setViewportSize({ width: 768, height: 1024 });
  await expectNoHorizontalOverflow();
  await capture("employee-management-populated-tablet");
  await page.setViewportSize({ width: 390, height: 844 });
  await expectNoHorizontalOverflow();
  await capture("employee-management-populated-mobile");
  await page.goto(`/settings${tenantQuery}`);
  await expect(page.locator("main h1").first()).toBeVisible();
  await capture("settings");

  await page.goto("/not-a-real-route");
  await expect(page.locator("main h1").first()).toBeVisible();
  await capture("not-found");

  await writeFile(
    `${artifactDirectory}/browser-report.json`,
    JSON.stringify({ screenshots, consoleErrors, pageErrors, failedRequests, apiErrorResponses }, null, 2),
  );
});
