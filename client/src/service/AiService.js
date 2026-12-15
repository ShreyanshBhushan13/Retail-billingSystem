import apiClient from "./apiClient";

export const fetchAiStatus = async () => {
  return await apiClient.get("/ai/status");
};

export const askStoreCopilot = async (question, language = "English") => {
  return await apiClient.post("/ai/ask", { question, language }, { timeout: 15000 });
};

export const sendMultimodalChat = async (
  file,
  question = "",
  history = "",
  language = "English"
) => {
  const formData = new FormData();
  if (file) {
    formData.append("file", file);
  }
  if (question && question.trim()) {
    formData.append("question", question.trim());
  }
  if (history && history.trim()) {
    formData.append("history", history.trim());
  }
  formData.append("language", language || "English");
  return await apiClient.post("/ai/chat", formData, { timeout: 15000 });
};

export const generateRestockPlan = async (language = "English") => {
  return await apiClient.post("/ai/restock-plan", { language }, { timeout: 15000 });
};

export const fetchDemandForecast = async (force = false, language = "English") => {
  const params = { language: language || "English" };
  if (force) {
    params.force = true;
  }
  return await apiClient.get("/ai/forecast", { params, timeout: 15000 });
};

export const fetchAiAnomalies = async () => apiClient.get("/ai/anomalies", { timeout: 12000 });

export const parseVoiceCart = async (transcript, language = "English") =>
  apiClient.post("/ai/voice-cart", { transcript, language }, { timeout: 12000 });

export const scanSupplierInvoice = async (file) => {
  const formData = new FormData();
  formData.append("file", file);
  return apiClient.post("/ai/admin/invoice-scan", formData);
};

export const receiveScannedInvoice = async (invoice) =>
  apiClient.post("/ai/admin/invoice-receive", invoice);

export const generatePurchasePlan = async (budget, leadTimeDays, language = "English") =>
  apiClient.post("/ai/admin/purchase-plan", {
    budget: budget === "" || budget == null ? null : Number(budget),
    leadTimeDays: Number(leadTimeDays),
    language,
  });

export const fetchCatalogAudit = async () => apiClient.get("/ai/admin/catalog-audit");

export const fetchExpiryAdvisor = async (days = 30) =>
  apiClient.get(`/ai/expiry-advisor?days=${days}`);

export const fetchCartUpsell = async (itemIds = []) =>
  apiClient.post("/ai/upsell", { itemIds });
