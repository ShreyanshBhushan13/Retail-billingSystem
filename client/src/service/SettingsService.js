import apiClient from "./apiClient";

export const fetchPublicStoreSettings = async () => {
  return await apiClient.get("/settings/public");
};

export const fetchStoreSettings = async () => {
  return await apiClient.get("/settings");
};

export const updateStoreSettings = async (formData) => {
  return await apiClient.put("/admin/settings", formData);
};
