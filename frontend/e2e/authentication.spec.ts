import { randomUUID } from "node:crypto";
import { expect, test } from "@playwright/test";

const apiOrigin = process.env.E2E_API_ORIGIN;
const email = process.env.E2E_TEST_EMAIL;
const password = process.env.E2E_TEST_PASSWORD;

test("logs in, creates and runs a tenant workflow, and approves it against the live backend", async ({ page }) => {
  test.setTimeout(180_000);
  if (!apiOrigin || !email || !password) {
    throw new Error("The live E2E stack must provide the API origin and test-user credentials.");
  }

  const tenantRequests: string[] = [];
  page.on("request", (request) => {
    const url = new URL(request.url());
    if (url.pathname.includes("/api/v1/tenants/")) tenantRequests.push(url.href);
  });

  await page.goto("/login");
  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password").fill(password);
  const loginResponsePromise = page.waitForResponse((response) =>
    new URL(response.url()).pathname.endsWith("/api/v1/auth/login"));
  await page.getByRole("button", { name: "Sign in" }).click();
  expect((await loginResponsePromise).status()).toBe(200);
  await expect(page.getByRole("heading", { name: "Dashboard" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "No active workspace" })).toBeVisible();

  const csrfResponse = await page.request.get(`${apiOrigin}/api/v1/auth/csrf`);
  expect(csrfResponse.ok()).toBeTruthy();
  const csrf = (await csrfResponse.json()) as { headerName: string; token: string };
  const tenantName = `Live E2E ${randomUUID().slice(0, 8)}`;
  const tenantSlug = `live-e2e-${randomUUID().replaceAll("-", "")}`;
  const tenantResponse = await page.request.post(`${apiOrigin}/api/v1/tenants`, {
    headers: { [csrf.headerName]: csrf.token },
    data: { name: tenantName, slug: tenantSlug },
  });
  expect(tenantResponse.status()).toBe(201);
  const tenant = (await tenantResponse.json()) as { id: string };
  const tenantId = tenant.id;

  await page.reload();
  await page.goto(`/?tenantId=${tenantId}`);
  await expect(
    page.getByRole("banner").getByText(tenantName, { exact: true }),
  ).toBeVisible();
  await page.goto(`/workflows?tenantId=${tenantId}`);
  await expect(
    page.getByRole("heading", { name: "Design and manage workflows", exact: true }),
  ).toBeVisible();
  await page.getByRole("button", { name: /create workflow/i }).click();
  const createDialog = page.getByRole("dialog");
  await createDialog.getByLabel("Workflow name").fill("Live approval workflow");
  await createDialog.getByLabel(/description/i).fill("Workflow created in a live integration test.");
  const createWorkflowResponsePromise = page.waitForResponse((response) =>
    response.request().method() === "POST"
    && new URL(response.url()).pathname === `/api/v1/tenants/${tenantId}/workflows`);
  await createDialog.getByRole("button", { name: /create workflow/i }).click();
  const createWorkflowResponse = await createWorkflowResponsePromise;
  expect(createWorkflowResponse.status()).toBe(201);
  const createdWorkflow = (await createWorkflowResponse.json()) as { id: string };
  const workflowId = createdWorkflow.id;
  await page.goto(`/workflows/${workflowId}?tenantId=${tenantId}`);
  const workflowUrl = `${apiOrigin}/api/v1/tenants/${tenantId}/workflows/${workflowId}`;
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

  await page.reload();
  await page.getByRole("button", { name: "Publish version" }).click();
  await page.getByRole("button", { name: "Validate and publish" }).click();
  await expect(page.getByText("PUBLISHED", { exact: true }).first()).toBeVisible();

  const instanceResponse = await page.request.post(
    `${apiOrigin}/api/v1/tenants/${tenantId}/workflow-instances`,
    {
      headers: {
        [csrf.headerName]: csrf.token,
        "Idempotency-Key": `live-e2e-${randomUUID()}`,
      },
      data: { workflowId, inputData: { name: "Live approval request" } },
    },
  );
  expect(instanceResponse.status()).toBe(201);
  const instance = (await instanceResponse.json()) as { id: string };
  let pendingTask: { id: string; workflowInstanceId: string; status: string } | undefined;
  await expect.poll(async () => {
    const response = await page.request.get(
      `${apiOrigin}/api/v1/tenants/${tenantId}/approval-tasks?page=0&size=20`,
    );
    if (!response.ok()) return "unavailable";
    const body = (await response.json()) as {
      content: Array<{ id: string; workflowInstanceId: string; status: string }>;
    };
    pendingTask = body.content.find((task) => task.workflowInstanceId === instance.id);
    return pendingTask?.status ?? "waiting";
  }, { timeout: 30_000 }).toBe("PENDING");

  await page.goto(`/approvals/${pendingTask!.id}?tenantId=${tenantId}`);
  await expect(page.getByRole("heading", { name: "Approval details" })).toBeVisible();
  await page.getByRole("button", { name: "Approve", exact: true }).click();
  await page.getByRole("button", { name: "Confirm approval" }).click();
  await expect(page.getByText("Approved", { exact: true }).first()).toBeVisible();

  let finalStatus = "";
  await expect.poll(async () => {
    const response = await page.request.get(
      `${apiOrigin}/api/v1/tenants/${tenantId}/workflow-instances/${instance.id}`,
    );
    if (!response.ok()) return "unavailable";
    const body = (await response.json()) as { status: string };
    finalStatus = body.status;
    return finalStatus;
  }, { timeout: 30_000 }).toBe("COMPLETED");

  expect(tenantRequests.length).toBeGreaterThan(0);
  expect(tenantRequests.every((url) => new URL(url).pathname.includes(`/tenants/${tenantId}/`))).toBe(true);
});
