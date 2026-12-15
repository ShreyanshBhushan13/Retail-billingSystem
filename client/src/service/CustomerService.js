import apiClient from "./apiClient";

export const lookupCustomerByPhone = async (phone) => {
  return await apiClient.get("/customers/lookup", { params: { phone } });
};

export const fetchTopCustomers = async () => {
  return await apiClient.get("/customers/top");
};

export const fetchCustomerLedger = async (phone) => {
  return await apiClient.get(`/customers/${encodeURIComponent(phone)}/orders`);
};

export const fetchCustomerSegments = async () => {
  return await apiClient.get("/customers/segments");
};
