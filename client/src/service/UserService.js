import apiClient from "./apiClient";

export const addUser = async (user) => {
  return await apiClient.post("/admin/register", user);
};

export const updateUserRole = async (id, role) => {
  return await apiClient.patch(`/admin/users/${id}/role`, { role });
};

export const deleteUser = async (id) => {
  return await apiClient.delete(`/admin/users/${id}`);
};

export const fetchUsers = async () => {
  return await apiClient.get("/admin/users");
};
