import apiClient from "./apiClient";

export const createCashier = async (account) =>
  apiClient.post("/admin/users", account);

export const resetUserPassword = async (id, password) =>
  apiClient.patch(`/admin/users/${id}/password`, { password });

export const fetchRecentCashierLogins = async () =>
  apiClient.get("/admin/cashier-logins");

export const updateUserAccess = async (id, approved) =>
  apiClient.patch(`/admin/users/${id}/access`, { approved });

export const updateUserRole = async (id, role) => {
  return await apiClient.patch(`/admin/users/${id}/role`, { role });
};

export const deleteUser = async (id) => {
  return await apiClient.delete(`/admin/users/${id}`);
};

export const fetchUsers = async () => {
  return await apiClient.get("/admin/users");
};
