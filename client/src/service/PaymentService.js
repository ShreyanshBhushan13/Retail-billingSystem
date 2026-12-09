import apiClient from "./apiClient";

export const createRazorpayOrder = async (data) => {
  return await apiClient.post("/payments/create-order", data);
};

export const verifyPayment = async (paymentdata) => {
  return await apiClient.post("/payments/verify", paymentdata);
};
