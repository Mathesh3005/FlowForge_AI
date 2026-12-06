// Runtime validation coverage for: API error message handling
import { describe, expect, it } from "vitest";
import { getErrorMessage } from "./utils";

describe("getErrorMessage", () => {
  it("uses the documented detail from an Axios error", () => {
    const error = {
      isAxiosError: true,
      response: {
        status: 400,
        data: {
          status: 400,
          code: "VALIDATION_ERROR",
          detail: "One or more fields are invalid.",
          instance: "/api/v1/auth/login",
          correlationId: "test-correlation-id",
          fieldErrors: [],
        },
      },
    };

    expect(getErrorMessage(error, "Try again.")).toBe(
      "One or more fields are invalid.",
    );
  });

  it("uses the provided fallback for non-Axios errors", () => {
    expect(getErrorMessage(new Error("internal detail"), "Try again.")).toBe(
      "Try again.",
    );
  });

  it("does not display internal details from server errors", () => {
    const error = {
      isAxiosError: true,
      response: {
        status: 500,
        data: {
          status: 500,
          code: "INTERNAL_ERROR",
          detail: "Database password leaked by faulty server.",
          instance: "/api/v1/auth/login",
          correlationId: "test-correlation-id",
          fieldErrors: [],
        },
      },
    };

    expect(getErrorMessage(error, "Try again.")).toBe(
      "The service is temporarily unavailable. Try again later.",
    );
  });
});
