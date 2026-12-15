import { createContext, useContext } from "react";

export type Theme = "dark" | "light";

const themeStorageKey = "flowforge-theme";

export interface ThemeContextValue {
  theme: Theme;
  toggleTheme: () => void;
}

export const ThemeContext = createContext<ThemeContextValue | null>(null);

export function readThemePreference(): Theme {
  try {
    const preference = window.localStorage.getItem(themeStorageKey);
    return preference === "light" || preference === "dark"
      ? preference
      : "dark";
  } catch (error) {
    console.warn("Unable to read the saved theme preference.", error);
    return "dark";
  }
}

export function initializeThemePreference() {
  const theme = readThemePreference();
  document.documentElement.dataset.theme = theme;
  return theme;
}

export function useTheme() {
  const context = useContext(ThemeContext);
  if (!context) {
    throw new Error("useTheme must be used within a ThemeProvider.");
  }
  return context;
}
