import apiClient from "./apiClient";

export const login = async (data) => {
  return await apiClient.post("/login", data);
};
