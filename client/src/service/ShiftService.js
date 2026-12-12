import apiClient from "./apiClient";

export const fetchCurrentShift = async () => {
  return await apiClient.get("/shifts/current");
};

export const openShift = async (openingCash, notes = "") => {
  return await apiClient.post("/shifts/open", { openingCash, notes });
};

export const closeShift = async (actualCash, notes = "") => {
  return await apiClient.post("/shifts/close", { actualCash, notes });
};

export const fetchShiftHistory = async () => {
  return await apiClient.get("/shifts");
};
