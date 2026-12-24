// src/services/userService.js
import api from "./api";

export async function loginRequest(username, password) {
  const { data } = await api.post("/api/user/login", { username, password });
  return data; 
}

export async function registerRequest(username, password) {
  const { data } = await api.post("/api/user/register", { username, password });
  return data;
}

export const fetchRole = async () => {
  const { data } = await api.get("/api/user/me");
  return data.role;
};

export const getCurrentUser = async () => {
  const { data } = await api.get("/api/user/me");
  return data;
};

export const refreshAccessToken = async () => {
  const { data } = await api.post("/api/user/refresh");
  return data;
};

export const logoutRequest = () => api.post("/api/user/logout");

export const changeUsername = (newUsername) =>
  api.patch("/api/user/username", { newUsername });

export const changePassword = (currentPassword, newPassword) =>
  api.patch("/api/user/password", { currentPassword, newPassword });

/* ---- second sign-in step ---- */

export const passkeyLoginOptions = async (mfaToken) => {
  const { data } = await api.post("/api/user/login/passkey/options", { mfaToken });
  return data;
};

export const passkeyLoginVerify = async (mfaToken, credential) => {
  const { data } = await api.post("/api/user/login/passkey/verify", { mfaToken, credential });
  return data;
};

export const recoveryLogin = async (mfaToken, code) => {
  const { data } = await api.post("/api/user/login/recovery", { mfaToken, code });
  return data;
};

/* ---- managing passkeys ---- */

export const listPasskeys = async () => {
  const { data } = await api.get("/api/passkeys");
  return data;
};

export const startPasskeyRegistration = async (currentPassword) => {
  const { data } = await api.post("/api/passkeys/register/options", { currentPassword });
  return data;
};

export const finishPasskeyRegistration = async (ceremonyId, credential, nickname) => {
  const { data } = await api.post("/api/passkeys/register/verify", { ceremonyId, credential, nickname });
  return data;
};

export const removePasskey = (id, currentPassword) =>
  api.delete(`/api/passkeys/${id}`, { data: { currentPassword } });

export const regenerateRecoveryCodes = async (currentPassword) => {
  const { data } = await api.post("/api/passkeys/recovery-codes", { currentPassword });
  return data;
};
