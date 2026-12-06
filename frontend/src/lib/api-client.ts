import axios, {
  AxiosHeaders,
  type InternalAxiosRequestConfig,
} from "axios";
import { getApiErrorResponse } from "./api-errors";

interface CsrfResponse {
  headerName: string;
  token: string;
}

const apiClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || "/api/v1",
  withCredentials: true,
  headers: {
    Accept: "application/json",
    "Content-Type": "application/json",
  },
});

let csrfRequest: Promise<CsrfResponse> | null = null;

async function getCsrfToken() {
  if (!csrfRequest) {
    csrfRequest = apiClient
      .get<CsrfResponse>("/auth/csrf")
      .then(({ data }) => {
        if (
          !data ||
          typeof data !== "object" ||
          typeof data.headerName !== "string" ||
          !/^[!#$%&'*+.^_`|~0-9A-Za-z-]+$/.test(data.headerName) ||
          typeof data.token !== "string" ||
          data.token.length === 0
        ) {
          throw new Error("The server returned an invalid CSRF token response.");
        }
        return data;
      })
      .catch((error: unknown) => {
        csrfRequest = null;
        throw error;
      });
  }
  return csrfRequest;
}

apiClient.interceptors.request.use(
  async (config: InternalAxiosRequestConfig) => {
    const method = config.method?.toLowerCase();
    if (method && ["post", "put", "patch", "delete"].includes(method)) {
      const csrf = await getCsrfToken();
      const headers = AxiosHeaders.from(config.headers);
      headers.set(csrf.headerName, csrf.token);
      config.headers = headers;
    }
    return config;
  },
);

apiClient.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const apiError = getApiErrorResponse(error);
    if (apiError?.status === 403 && apiError.code === "FORBIDDEN") {
      clearCsrfToken();
    }
    return Promise.reject(error);
  },
);

export function clearCsrfToken() {
  csrfRequest = null;
}

export { apiClient };
