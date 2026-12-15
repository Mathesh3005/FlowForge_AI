// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
} from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { useTheme } from "./theme";
import { ThemeProvider } from "./theme-provider";

function ThemePreferenceControl() {
  const { theme, toggleTheme } = useTheme();
  return (
    <button onClick={toggleTheme} type="button">
      {theme}
    </button>
  );
}

describe("theme preference", () => {
  afterEach(cleanup);

  beforeEach(() => {
    window.localStorage.clear();
    document.documentElement.dataset.theme = "dark";
  });

  it("defaults to dark and persists only the selected theme", () => {
    render(
      <ThemeProvider>
        <ThemePreferenceControl />
      </ThemeProvider>,
    );

    expect(screen.getByRole("button")).toHaveTextContent("dark");
    expect(document.documentElement).toHaveAttribute("data-theme", "dark");

    fireEvent.click(screen.getByRole("button"));

    expect(screen.getByRole("button")).toHaveTextContent("light");
    expect(document.documentElement).toHaveAttribute("data-theme", "light");
    expect(window.localStorage.length).toBe(1);
    expect(window.localStorage.getItem("flowforge-theme")).toBe("light");
  });

  it("restores a saved theme preference", () => {
    window.localStorage.setItem("flowforge-theme", "light");

    render(
      <ThemeProvider>
        <ThemePreferenceControl />
      </ThemeProvider>,
    );

    expect(screen.getByRole("button")).toHaveTextContent("light");
  });
});
