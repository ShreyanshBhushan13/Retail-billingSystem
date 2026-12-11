import apiClient from "./apiClient";

export const fetchInventoryReport = (days = 90) => apiClient.get(`/admin/inventory/reports?days=${days}`);
export const fetchPurchaseOrders = () => apiClient.get("/admin/purchase-orders");
export const createPurchaseOrder = (request) => apiClient.post("/admin/purchase-orders", request);
export const receivePurchaseOrder = (number) => apiClient.post(`/admin/purchase-orders/${encodeURIComponent(number)}/receive`);
export const cancelPurchaseOrder = (number) => apiClient.post(`/admin/purchase-orders/${encodeURIComponent(number)}/cancel`);
