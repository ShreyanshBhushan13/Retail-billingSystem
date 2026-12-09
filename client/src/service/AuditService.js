import apiClient from "./apiClient";

export const fetchAuditLogs = async () => {
  return await apiClient.get("/admin/audit-logs");
};
