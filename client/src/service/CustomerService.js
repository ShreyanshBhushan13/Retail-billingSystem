import apiClient from "./apiClient";

export const lookupCustomerByPhone = async (phone) => {
  return await apiClient.get("/customers/lookup", { params: { phone } });
};

export const fetchTopCustomers = async () => {
  return await apiClient.get("/customers/top");
};
