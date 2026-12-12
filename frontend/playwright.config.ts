import { defineConfig, devices } from "@playwright/test";

const frontendPort = Number(process.env.E2E_FRONTEND_PORT ?? 4173);
const frontendOrigin = `http://127.0.0.1:${frontendPort}`;
const backendOrigin =
  process.env.E2E_API_ORIGIN ?? "http://127.0.0.1:8080";
const chromiumExecutablePath = process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH;

export default defineConfig({
  testDir: "./e2e",
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  reporter: "list",
  use: {
    baseURL: frontendOrigin,
    launchOptions: chromiumExecutablePath
      ? { executablePath: chromiumExecutablePath }
      : {},
    trace: "retain-on-failure",
  },
  projects: [
    {
      name: "chromium",
      use: { ...devices["Desktop Chrome"] },
    },
  ],
  webServer: {
    command: `npm run dev -- --host 127.0.0.1 --port ${frontendPort} --strictPort`,
    url: frontendOrigin,
    env: {
      VITE_API_BASE_URL: "/api/v1",
      VITE_API_PROXY_TARGET: backendOrigin,
    },
    reuseExistingServer: false,
    timeout: 30_000,
  },
});
