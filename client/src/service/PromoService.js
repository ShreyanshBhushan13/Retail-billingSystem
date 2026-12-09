import apiClient from "./apiClient";

export const createPromo = async (promo) => {
  return await apiClient.post("/admin/promos", promo);
};

export const fetchPromos = async () => {
  return await apiClient.get("/admin/promos");
};

export const togglePromo = async (id) => {
  return await apiClient.patch(`/admin/promos/${id}/toggle`);
};

export const deletePromo = async (id) => {
  return await apiClient.delete(`/admin/promos/${id}`);
};

export const validatePromoCode = async (code, subtotal) => {
  return await apiClient.get("/promos/validate", {
    params: { code, subtotal },
  });
};
