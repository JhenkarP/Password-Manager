// src/services/api.js
import axios from "axios";

export const api = axios.create({
  // Same-origin by default: the Vite dev proxy and the Caddy reverse proxy both forward /api.
  baseURL: import.meta.env.VITE_BACKEND_URL ?? "",
  withCredentials: true,
});

let isRefreshing = false;
let failedQueue = [];

/** Wakes up the callers that were waiting for a token refresh: gives them the new token, or the failure. */
const processQueue = (error, token = null) => {
  failedQueue.forEach((prom) => {
    if (error) prom.reject(error);
    else prom.resolve(token);
  });
  failedQueue = [];
};

api.interceptors.request.use((config) => {
  // Placeholder for per-request token handling; requests currently pass through unchanged.
  return config;
});

// When a request fails with 401, get a new access token with the refresh cookie and retry the request once.
// Requests that arrive during a refresh wait for it. If the refresh fails, the user is sent to the login page.
api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error.config;

    if (
      error.response?.status === 401 &&
      !originalRequest._retry &&
      !originalRequest.url.includes("/refresh") &&
      !originalRequest.url.includes("/api/user/login")
    ) {
      originalRequest._retry = true;

      if (isRefreshing) {
        return new Promise((resolve, reject) => {
          failedQueue.push({ resolve, reject });
        })
          .then((token) => {
            if (token) {
              originalRequest.headers["Authorization"] = "Bearer " + token;
            }
            return api(originalRequest);
          })
          .catch(Promise.reject);
      }

      isRefreshing = true;

      try {
        const res = await api.post("/api/user/refresh");
        const { token } = res.data;

        setAuth(token);
        processQueue(null, token);

        originalRequest.headers["Authorization"] = "Bearer " + token;
        return api(originalRequest);
      } catch (err) {
        console.error("Refresh token failed:", err?.response?.status);
        processQueue(err, null);
        clearAuth();
        window.location.href = "/login";
        return Promise.reject(err);
      } finally {
        isRefreshing = false;
      }
    }

    return Promise.reject(error);
  }
);

/** Sends the access token with every request, or stops sending one when called with no token. */
export function setAuth(token = null) {
  if (token) {
    api.defaults.headers.common["Authorization"] = `Bearer ${token}`;
  } else {
    delete api.defaults.headers.common["Authorization"];
  }
}

/** Stops sending the access token, for example after sign-out. */
export function clearAuth() {
  delete api.defaults.headers.common["Authorization"];
}

export default api;
