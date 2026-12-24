// src/services/credentialService.js
import api from "./api";

/** Loads the signed-in user's saved credentials. */
export const fetchAll  = () =>
  api.get("/api/credentials/me").then((r) => r.data);

/** Saves a new credential. */
export const addOne    = (dto) =>
  api.post("/api/credentials/add", dto).then((r) => r.data);

/** Updates an existing credential. */
export const updateOne = (id, dto) =>
  api.put("/api/credentials/change", { id, ...dto }).then((r) => r.data);

/** Deletes a credential. */
export const deleteOne = (id) =>
  api.delete(`/api/credentials/delete/${id}`);
