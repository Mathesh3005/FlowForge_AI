import React from "react";
import ReactDOM from "react-dom/client";
import { App } from "./app/App";
import { initializeThemePreference } from "./app/theme";
import "./styles/index.css";

initializeThemePreference();

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
