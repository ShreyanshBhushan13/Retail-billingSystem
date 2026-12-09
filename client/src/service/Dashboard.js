import apiClient from "./apiClient";

export const fetchDashboardData = async (year) => {
  return await apiClient.get("/dashboard", {
    params: year ? { year } : {},
  });
};
