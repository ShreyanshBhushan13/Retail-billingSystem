import apiClient from "./apiClient";

export const login = async (data) => {
  return await apiClient.post("/login", data);
};

export const signUp = async (data) => apiClient.post("/auth/signup", data);

export const registerStore = async (data) => apiClient.post("/auth/register-store", data);

export const changeOwnPassword = async (data) => apiClient.put("/account/password", data);

export const fetchMyProfile = async () => apiClient.get("/account/me");

export const uploadMyProfileImage = async (file) => {
  const formData = new FormData();
  formData.append("file", file);
  return apiClient.post("/account/profile-image", formData);
};

export const removeMyProfileImage = async () => apiClient.delete("/account/profile-image");

export const resetAdminPasswordWithRecoveryCode = async (data) =>
  apiClient.post("/auth/recovery-reset", data);

