import apiClient from "./apiClient";

export const fetchPublicStoreSettings = async (storeCode) => {
  return await apiClient.get("/settings/public", {
    params: storeCode ? { storeCode } : undefined,
  });
};

export const fetchStoreSettings = async () => {
  return await apiClient.get("/settings");
};

export const updateStoreSettings = async (formData) => {
  return await apiClient.put("/admin/settings", formData);
};

export const updateLoyaltySettings = async (payload) => {
  return await apiClient.patch("/admin/settings/loyalty", payload);
};

export const generateStoreRecoveryCode = async () =>
  apiClient.post("/admin/settings/recovery-code");
