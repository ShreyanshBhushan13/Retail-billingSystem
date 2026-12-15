import axios from "axios";
import { AppConstants } from "../util/constants";

const apiClient = axios.create({
  baseURL: AppConstants.API_BASE_URL,
  timeout: 45000,
});

apiClient.interceptors.request.use((config) => {
  const endpoint = (config.url || "").split("?")[0];
  const isPublicAuthRequest = endpoint === "/login" || endpoint.startsWith("/auth/");
  const token = localStorage.getItem("token");
  if (token && !isPublicAuthRequest) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error.response?.status;
    const isAuthPage = ["/login", "/signup"].includes(window.location.pathname);
    if ((status === 401 || status === 403) && !isAuthPage) {
      if (status === 401 || !localStorage.getItem("token")) {
        localStorage.removeItem("token");
        localStorage.removeItem("role");
        window.location.href = "/login";
      }
    }
    return Promise.reject(error);
  }
);

export default apiClient;
