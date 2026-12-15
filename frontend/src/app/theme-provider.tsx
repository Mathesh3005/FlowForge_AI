import { useEffect, useState } from "react";
import type { PropsWithChildren } from "react";
import {
  readThemePreference,
  ThemeContext,
  type Theme,
} from "./theme";

export function ThemeProvider({ children }: PropsWithChildren) {
  const [theme, setTheme] = useState<Theme>(readThemePreference);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    try {
      window.localStorage.setItem("flowforge-theme", theme);
    } catch (error) {
      console.warn("Unable to save the theme preference.", error);
    }
    document
      .querySelector('meta[name="theme-color"]')
      ?.setAttribute("content", theme === "dark" ? "#0b0d12" : "#f5f6f8");
  }, [theme]);

  const value = {
    theme,
    toggleTheme: () =>
      setTheme((currentTheme) => (currentTheme === "dark" ? "light" : "dark")),
  };

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>;
}
