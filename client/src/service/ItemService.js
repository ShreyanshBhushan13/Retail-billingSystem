import apiClient from "./apiClient";

export const addItem = async (formData) => {
  return await apiClient.post("/admin/items", formData);
};

export const updateItem = async (itemId, formData) => {
  return await apiClient.put(`/admin/items/${itemId}`, formData);
};

export const deleteItem = async (itemId) => {
  return await apiClient.delete(`/admin/items/${itemId}`);
};

export const permanentlyDeleteItem = async (itemId) => {
  return await apiClient.delete(`/admin/items/${itemId}/permanent`);
};

export const fetchArchivedItems = async () => apiClient.get("/admin/items/archived");

export const restoreItem = async (itemId) => apiClient.post(`/admin/items/${itemId}/restore`);

export const fetchStockMovements = async (limit = 200) =>
  apiClient.get(`/admin/stock-movements?limit=${limit}`);

export const fetchInventoryLots = async (itemId) =>
  apiClient.get(`/admin/items/${encodeURIComponent(itemId)}/lots`);

export const fetchItems = async () => {
  return await apiClient.get("/items");
};

export const fetchLowStockItems = async () => {
  return await apiClient.get("/items/low-stock");
};

export const fetchExpiringItems = async (days = 30) => {
  return await apiClient.get(`/items/expiring?days=${days}`);
};

export const findItemBySku = async (sku) => {
  return await apiClient.get(`/items/sku/${encodeURIComponent(sku)}`);
};

export const updateItemStock = async (itemId, stockQuantity, lowStockThreshold) => {
  return await apiClient.patch(`/admin/items/${itemId}/stock`, {
    stockQuantity,
    lowStockThreshold,
  });
};

export const bulkImportItemsCsv = async (file) => {
  const formData = new FormData();
  formData.append("file", file);
  return await apiClient.post("/admin/items/bulk-import", formData);
};

export const generateMissingItemImages = async () => {
  return await apiClient.post("/admin/items/generate-missing-images");
};

export const aiAutofillItem = async (file, name = "", categoryName = "", language = "English") => {
  const formData = new FormData();
  if (file) {
    formData.append("file", file);
  }
  if (name && name.trim()) {
    formData.append("name", name.trim());
  }
  if (categoryName && categoryName.trim()) {
    formData.append("categoryName", categoryName.trim());
  }
  if (language) {
    formData.append("language", language);
  }
  return await apiClient.post("/admin/items/ai-autofill", formData);
};
