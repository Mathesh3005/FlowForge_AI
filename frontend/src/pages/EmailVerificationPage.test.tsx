// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import "@testing-library/jest-dom/vitest";
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { EmailVerificationPage } from "./EmailVerificationPage";
import { verifyEmail } from "../lib/auth-api";

vi.mock("../lib/auth-api", () => ({
  verifyEmail: vi.fn(),
}));

describe("EmailVerificationPage", () => {
  beforeEach(() => {
    vi.mocked(verifyEmail).mockResolvedValue(undefined);
  });

  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("submits the token from the URL fragment and confirms activation", async () => {
    const user = userEvent.setup();
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    });
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/verify-email#token=opaque-token"]}>
          <Routes>
            <Route path="/verify-email" element={<EmailVerificationPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    await user.click(screen.getByRole("button", { name: "Verify email" }));

    expect(verifyEmail).toHaveBeenCalledTimes(1);
    expect(vi.mocked(verifyEmail).mock.calls[0]?.[0]).toBe("opaque-token");
    expect(await screen.findByRole("heading", { name: "Email verified" })).toBeInTheDocument();
    expect(screen.queryByText("opaque-token")).not.toBeInTheDocument();
  });

  it("does not submit when the URL has no token", () => {
    const queryClient = new QueryClient();
    render(
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={["/verify-email"]}>
          <Routes>
            <Route path="/verify-email" element={<EmailVerificationPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(screen.getByRole("alert")).toHaveTextContent("missing its token");
    expect(verifyEmail).not.toHaveBeenCalled();
  });
});
