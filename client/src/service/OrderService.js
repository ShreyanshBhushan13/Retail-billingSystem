import apiClient from "./apiClient";

export const latestOrder = async (
  pageNo = 0,
  pageSize = 10,
  searchValue = "",
  filters = {}
) => {
  const params = {
    pageNo,
    pageSize,
    sortBy: "createdAt",
    orderBy: "desc",
    searchValue: searchValue.trim(),
  };
  if (filters.paymentMethod && filters.paymentMethod !== "ALL") {
    params.paymentMethod = filters.paymentMethod;
  }
  if (filters.status && filters.status !== "ALL") {
    params.status = filters.status;
  }
  if (filters.fromDate) {
    params.fromDate = filters.fromDate;
  }
  if (filters.toDate) {
    params.toDate = filters.toDate;
  }
  return await apiClient.get("/orders/latest", { params });
};

export const createOrder = async (order) => {
  return await apiClient.post("/orders", order);
};

export const reconcileOfflinePayment = async (order, paymentReference) => {
  return await apiClient.post("/orders/offline-reconcile", { order, paymentReference });
};

export const sendOrderReceipt = async (orderId) => {
  return await apiClient.post(`/orders/${encodeURIComponent(orderId)}/email-receipt`, null, { timeout: 10000 });
};

export const deleteOrder = async (orderId) => {
  return await apiClient.delete(`/orders/${orderId}`);
};

export const refundOrder = async (orderId, reason) => {
  return await apiClient.post(`/orders/${orderId}/refund`, { reason });
};

export const fetchGstReport = async ({ month, fromDate, toDate } = {}) => {
  const params = {};
  if (month) params.month = month;
  if (fromDate) params.fromDate = fromDate;
  if (toDate) params.toDate = toDate;
  return await apiClient.get("/orders/gst-report", { params });
};

export const summarizeOrders = async (language = "English", filters = {}) => {
  const payload = { language };
  if (filters.searchValue && filters.searchValue.trim()) {
    payload.searchValue = filters.searchValue.trim();
  }
  if (filters.paymentMethod && filters.paymentMethod !== "ALL") {
    payload.paymentMethod = filters.paymentMethod;
  }
  if (filters.status && filters.status !== "ALL") {
    payload.status = filters.status;
  }
  if (filters.fromDate) {
    payload.fromDate = filters.fromDate;
  }
  if (filters.toDate) {
    payload.toDate = filters.toDate;
  }
  return await apiClient.post("/orders/summarize", payload, { timeout: 15000 });
};
