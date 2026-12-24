// src/services/userService.js
import api from "./api";

/** Sends the username and password. Returns a session, or a second-step token when the account has a passkey. */
export async function loginRequest(username, password) {
  const { data } = await api.post("/api/user/login", { username, password });
  return data; 
}

/** Creates a new account. */
export async function registerRequest(username, password) {
  const { data } = await api.post("/api/user/register", { username, password });
  return data;
}

/** Returns the signed-in user's role. */
export const fetchRole = async () => {
  const { data } = await api.get("/api/user/me");
  return data.role;
};

/** Returns the signed-in user's profile and saved credentials. */
export const getCurrentUser = async () => {
  const { data } = await api.get("/api/user/me");
  return data;
};

/** Asks for a new access token using the refresh cookie. */
export const refreshAccessToken = async () => {
  const { data } = await api.post("/api/user/refresh");
  return data;
};

/** Ends the session on the server. */
export const logoutRequest = () => api.post("/api/user/logout");

/** Changes the signed-in user's username. */
export const changeUsername = (newUsername) =>
  api.patch("/api/user/username", { newUsername });

/** Changes the signed-in user's password. The server then ends all their sessions. */
export const changePassword = (currentPassword, newPassword) =>
  api.patch("/api/user/password", { currentPassword, newPassword });

/* ---- second sign-in step ---- */

/** Asks the server for the passkey challenge of a pending sign-in. */
export const passkeyLoginOptions = async (mfaToken) => {
  const { data } = await api.post("/api/user/login/passkey/options", { mfaToken });
  return data;
};

/** Sends the browser's signed passkey answer; on success the server starts the session. */
export const passkeyLoginVerify = async (mfaToken, credential) => {
  const { data } = await api.post("/api/user/login/passkey/verify", { mfaToken, credential });
  return data;
};

/** Signs in with a one-time recovery code instead of a passkey. */
export const recoveryLogin = async (mfaToken, code) => {
  const { data } = await api.post("/api/user/login/recovery", { mfaToken, code });
  return data;
};

/* ---- managing passkeys ---- */

/** Lists the user's passkeys and how many recovery codes remain. */
export const listPasskeys = async () => {
  const { data } = await api.get("/api/passkeys");
  return data;
};

/** Starts adding a passkey after confirming the password; returns the options for the browser. */
export const startPasskeyRegistration = async (currentPassword) => {
  const { data } = await api.post("/api/passkeys/register/options", { currentPassword });
  return data;
};

/** Sends the newly created passkey to the server to verify and save. */
export const finishPasskeyRegistration = async (ceremonyId, credential, nickname) => {
  const { data } = await api.post("/api/passkeys/register/verify", { ceremonyId, credential, nickname });
  return data;
};

/** Removes a passkey after confirming the password. */
export const removePasskey = (id, currentPassword) =>
  api.delete(`/api/passkeys/${id}`, { data: { currentPassword } });

/** Replaces the recovery codes with new ones after confirming the password. */
export const regenerateRecoveryCodes = async (currentPassword) => {
  const { data } = await api.post("/api/passkeys/recovery-codes", { currentPassword });
  return data;
};
