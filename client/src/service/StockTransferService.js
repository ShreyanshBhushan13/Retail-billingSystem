import apiClient from "./apiClient";

const endpoint = "/admin/stock-transfers";

export const fetchStockTransfers = () => apiClient.get(endpoint);
export const fetchTransferStores = () => apiClient.get(`${endpoint}/stores`);
export const requestStockTransfer = (request) => apiClient.post(endpoint, request);
export const approveStockTransfer = (number, request) => apiClient.post(`${endpoint}/${encodeURIComponent(number)}/approve`, request);
export const rejectStockTransfer = (number, notes) => apiClient.post(`${endpoint}/${encodeURIComponent(number)}/reject`, { notes });
export const dispatchStockTransfer = (number) => apiClient.post(`${endpoint}/${encodeURIComponent(number)}/dispatch`);
export const receiveStockTransfer = (number, request) => apiClient.post(`${endpoint}/${encodeURIComponent(number)}/receive`, request);
export const cancelStockTransfer = (number) => apiClient.post(`${endpoint}/${encodeURIComponent(number)}/cancel`);
