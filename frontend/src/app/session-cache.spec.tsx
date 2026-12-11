// @vitest-environment jsdom
import { QueryClient, QueryClientProvider, useQueryClient } from "@tanstack/react-query";
import { act, fireEvent, render, screen } from "@testing-library/react";
import "@testing-library/jest-dom/vitest";
import { describe, expect, it } from "vitest";
import { clearSessionCache } from "./session-cache";
import { useSessionMutation } from "./session-mutation";

const privateQueryKey = ["private", "tenant"] as const;

let resolveMutation: ((value: string) => void) | undefined;

function InFlightMutation() {
  const queryClient = useQueryClient();
  const mutation = useSessionMutation({
    mutationFn: () =>
      new Promise<string>((resolve) => {
        resolveMutation = resolve;
      }),
    onSuccess: (value) => {
      queryClient.setQueryData(privateQueryKey, value);
    },
  });

  return (
    <button onClick={() => mutation.mutate()} type="button">
      {mutation.isPending ? "Pending" : "Start mutation"}
    </button>
  );
}

describe("session cache cleanup", () => {
  it("does not restore private query data when an in-flight mutation succeeds after cleanup", async () => {
    resolveMutation = undefined;
    const queryClient = new QueryClient({
      defaultOptions: { mutations: { retry: false } },
    });
    queryClient.setQueryData(privateQueryKey, "private before logout");
    render(
      <QueryClientProvider client={queryClient}>
        <InFlightMutation />
      </QueryClientProvider>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Start mutation" }));
    expect(await screen.findByRole("button", { name: "Pending" })).toBeVisible();
    expect(resolveMutation).toBeDefined();

    act(() => clearSessionCache(queryClient));
    await act(async () => {
      resolveMutation?.("private after logout");
    });

    expect(queryClient.getQueryData(privateQueryKey)).toBeUndefined();
    queryClient.clear();
  });
});
