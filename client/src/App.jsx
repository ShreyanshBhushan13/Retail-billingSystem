import { Component, lazy, Suspense, useContext } from "react";
import { Navigate, Route, Routes, useLocation } from "react-router-dom";
import Menubar from "./components/Menubar/Menubar.jsx";
import { Toaster } from "react-hot-toast";
import { AppContext } from "./context/AppContext.jsx";

const Dashboard = lazy(() => import("./pages/Dashboard/Dashboard.jsx"));
const ManageCategory = lazy(() => import("./pages/ManageCategory/ManageCategory.jsx"));
const ManageUsers = lazy(() => import("./pages/ManageUsers/ManageUsers.jsx"));
const ManageItems = lazy(() => import("./pages/ManageItems/ManageItems.jsx"));
const ManagePromos = lazy(() => import("./pages/ManagePromos/ManagePromos.jsx"));
const StockTransfers = lazy(() => import("./pages/StockTransfers/StockTransfers.jsx"));
const ManageSettings = lazy(() => import("./pages/ManageSettings/ManageSettings.jsx"));
const Explore = lazy(() => import("./pages/Explore/Explore.jsx"));
const OfflineBills = lazy(() => import("./pages/OfflineBills/OfflineBills.jsx"));
const Login = lazy(() => import("./pages/Login/Login.jsx"));
const SignUp = lazy(() => import("./pages/SignUp/SignUp.jsx"));
const OrderHistory = lazy(() => import("./pages/OrderHistory/OrderHistory.jsx"));
const DemandForecast = lazy(() => import("./pages/DemandForecast/DemandForecast.jsx"));
const NotFound = lazy(() => import("./pages/NotFound/NotFound.jsx"));
const AiChatbotFloating = lazy(() => import("./components/AiChatbot/AiChatbotFloating.jsx"));

class RouteErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false, message: "" };
  }

  static getDerivedStateFromError(error) {
    return { hasError: true, message: error?.message || "Unexpected display error." };
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="p-4 text-light">
          <div className="alert alert-danger">
            <h5 className="mb-1">Unable to render this page</h5>
            <div className="small mb-3">{this.state.message}</div>
            <button
              type="button"
              className="btn btn-warning btn-sm"
              onClick={() => window.location.reload()}
            >
              Reload Page
            </button>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}

const LoginRoute = ({ element }) => {
  const { auth } = useContext(AppContext);
  if (auth.token) {
    return <Navigate to="/dashboard" replace />;
  }
  return element;
};

const ProtectedRoute = ({ element, allowedRoles }) => {
  const { auth, authLoading } = useContext(AppContext);
  if (authLoading) {
    return <div className="p-4 text-light">Loading...</div>;
  }
  if (!auth.token) {
    return <Navigate to="/login" replace />;
  }
  if (allowedRoles && auth.role && !allowedRoles.includes(auth.role)) {
    return <Navigate to="/dashboard" replace />;
  }
  return element;
};

const App = () => {
  const location = useLocation();
  const { auth } = useContext(AppContext);
  const isAuthPage = ["/login", "/signup", "/forgot-password"].includes(location.pathname);
  const showFloatingChat =
    Boolean(auth?.token) && !["/login", "/signup", "/forgot-password", "/dashboard"].includes(location.pathname);

  return (
    <div>
      {!isAuthPage && <Menubar />}
      <Toaster
        position="top-center"
        containerStyle={{ zIndex: 2000 }}
        toastOptions={{
          duration: 2400,
          style: {
            background: "#1e293b",
            color: "#f8fafc",
            border: "1px solid rgba(148, 163, 184, 0.28)",
            borderRadius: "12px",
            padding: "10px 14px",
            boxShadow: "0 14px 36px rgba(0, 0, 0, 0.35)",
            fontSize: "0.88rem",
            maxWidth: "420px",
          },
          success: {
            iconTheme: { primary: "#22c55e", secondary: "#0f172a" },
          },
          error: {
            duration: 3400,
            iconTheme: { primary: "#ef4444", secondary: "#0f172a" },
          },
        }}
      />
      <RouteErrorBoundary>
      <Suspense fallback={<div className="p-4 text-light" role="status">Loading page...</div>}>
      <Routes>
        <Route
          path="/dashboard"
          element={<ProtectedRoute element={<Dashboard />} allowedRoles={["ROLE_USER", "ROLE_ADMIN"]} />}
        />
        <Route
          path="/explore"
          element={<ProtectedRoute element={<Explore />} allowedRoles={["ROLE_USER", "ROLE_ADMIN"]} />}
        />
        <Route
          path="/orders"
          element={<ProtectedRoute element={<OrderHistory />} allowedRoles={["ROLE_USER", "ROLE_ADMIN"]} />}
        />
        <Route
          path="/forecast"
          element={<ProtectedRoute element={<DemandForecast />} allowedRoles={["ROLE_USER", "ROLE_ADMIN"]} />}
        />
        <Route
          path="/offline-bills"
          element={<ProtectedRoute element={<OfflineBills />} allowedRoles={["ROLE_USER", "ROLE_ADMIN"]} />}
        />
        {/* Admin only routes */}
        <Route
          path="/category"
          element={<ProtectedRoute element={<ManageCategory />} allowedRoles={["ROLE_ADMIN"]} />}
        />
        <Route
          path="/users"
          element={<ProtectedRoute element={<ManageUsers />} allowedRoles={["ROLE_ADMIN"]} />}
        />
        <Route
          path="/items"
          element={<ProtectedRoute element={<ManageItems />} allowedRoles={["ROLE_ADMIN"]} />}
        />
        <Route
          path="/promos"
          element={<ProtectedRoute element={<ManagePromos />} allowedRoles={["ROLE_ADMIN"]} />}
        />
        <Route
          path="/stock-transfers"
          element={<ProtectedRoute element={<StockTransfers />} allowedRoles={["ROLE_ADMIN"]} />}
        />
        <Route
          path="/settings"
          element={<ProtectedRoute element={<ManageSettings />} allowedRoles={["ROLE_ADMIN"]} />}
        />

        <Route path="/login" element={<LoginRoute element={<Login />} />} />
        <Route path="/forgot-password" element={<Login />} />
        <Route path="/signup" element={<LoginRoute element={<SignUp />} />} />
        <Route path="/" element={<Navigate to="/login" replace />} />
        <Route path="*" element={<NotFound />} />
      </Routes>
      {showFloatingChat && <AiChatbotFloating />}
      </Suspense>
      </RouteErrorBoundary>
    </div>
  );
};

export default App;
