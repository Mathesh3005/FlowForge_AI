import type { To } from "react-router-dom";

export function getReturnDestination(state: unknown): To {
  if (typeof state !== "object" || state === null || !("from" in state)) {
    return "/";
  }

  const from = state.from;
  if (
    typeof from !== "object" ||
    from === null ||
    !("pathname" in from) ||
    typeof from.pathname !== "string"
  ) {
    return "/";
  }

  const pathname = from.pathname;
  if (
    !pathname.startsWith("/") ||
    pathname.startsWith("//") ||
    pathname.includes("\\") ||
    /[\t\r\n]/.test(pathname)
  ) {
    return "/";
  }

  const destination: { pathname: string; search?: string; hash?: string } = {
    pathname,
  };
  if ("search" in from && typeof from.search === "string") {
    destination.search = from.search;
  }
  if ("hash" in from && typeof from.hash === "string") {
    destination.hash = from.hash;
  }
  return destination;
}
