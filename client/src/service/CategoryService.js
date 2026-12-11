import apiClient from "./apiClient";

export const addCategory = async (category) => {
  return await apiClient.post("/admin/categories", category);
};

export const updateCategory = async (categoryId, formData) => {
  return await apiClient.put(`/admin/categories/${categoryId}`, formData);
};

export const deleteCategory = async (categoryId) => {
  return await apiClient.delete(`/admin/categories/${categoryId}`);
};

export const permanentlyDeleteCategory = async (categoryId) => {
  return await apiClient.delete(`/admin/categories/${categoryId}/permanent`);
};

export const fetchCategories = async () => {
  return await apiClient.get("/categories");
};

export const fetchArchivedCategories = async () => apiClient.get("/admin/categories/archived");

export const restoreCategory = async (categoryId) =>
  apiClient.post(`/admin/categories/${categoryId}/restore`);

export const generateCategoryImage = async (name) =>
  apiClient.post("/ai/admin/category-image", { name });

export const aiAutofillCategory = async (name, language = "English") =>
  apiClient.post("/ai/admin/category-autofill", { name, language });

export const generateMissingCategoryImages = async () =>
  apiClient.post("/admin/categories/generate-missing-images");
