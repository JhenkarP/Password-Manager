// src/services/adminService.js
import api from "./api";

/** Lists every user with their credentials, for the admin page. */
export const getAllUsers = () =>
  api.get("/api/admin/users");

/** Creates a regular user. */
export const addUser = (username, password) =>
  api.post("/api/admin/add-user", { username, password });

/** Deletes a user and everything stored for them. */
export const deleteUserById = (id) =>
  api.delete(`/api/admin/delete-user/${id}`);

/** Removes a user's passkeys and recovery codes. */
export const resetUserPasskeys = (id) =>
  api.delete(`/api/admin/users/${id}/passkeys`);

/** Sets a new password for a user and signs them out everywhere. */
export const resetUserPassword = (id, newPassword) =>
  api.patch(`/api/admin/users/${id}/password`, { newPassword });

/** Deletes one saved credential from a user. */
export const deleteCredentialFromUser = (userId, credId) =>
  api.delete(`/api/admin/delete-credential/${userId}/${credId}`);
