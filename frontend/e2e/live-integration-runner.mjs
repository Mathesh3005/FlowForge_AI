import { spawnSync } from "node:child_process";
import { resolve } from "node:path";
import { fileURLToPath } from "node:url";

const frontendRoot = resolve(fileURLToPath(new URL("..", import.meta.url)));
const backendRoot = resolve(frontendRoot, "..", "backend");
const environment = { ...process.env };

for (const name of [
  "GEMINI_API_KEY",
  "GOOGLE_API_KEY",
  "OPENAI_API_KEY",
  "AI_SERVICE_SHARED_SECRET",
  "DB_PASSWORD",
  "MAIL_PASSWORD",
  "SPRING_DATASOURCE_PASSWORD",
]) {
  delete environment[name];
}

const isWindows = process.platform === "win32";
const command = isWindows ? (process.env.ComSpec ?? "cmd.exe") : resolve(backendRoot, "mvnw");
const args = isWindows
  ? ["/d", "/c", "call .\\mvnw.cmd -B -Dtest=LiveFrontendIntegrationTest test"]
  : ["-B", "-Dtest=LiveFrontendIntegrationTest", "test"];
const result = spawnSync(command, args, {
  cwd: backendRoot,
  env: environment,
  stdio: "inherit",
  windowsHide: true,
});

if (result.error) {
  console.error(`Unable to run the live integration test: ${result.error.message}`);
  process.exitCode = 1;
} else {
  process.exitCode = result.status ?? 1;
}