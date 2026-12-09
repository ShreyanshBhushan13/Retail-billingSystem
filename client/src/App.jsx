import { lazy, Suspense, useContext } from "react";
import { Navigate, Route, Routes, useLocation } from "react-router-dom";
import Menubar from "./components/Menubar/Menubar.jsx";
import { Toaster } from "react-hot-toast";
import { AppContext } from "./context/AppContext.jsx";

const Dashboard = lazy(() => import("./pages/Dashboard/Dashboard.jsx"));
const ManageCategory = lazy(() => import("./pages/ManageCategory/ManageCategory.jsx"));
const ManageUsers = lazy(() => import("./pages/ManageUsers/ManageUsers.jsx"));
const ManageItems = lazy(() => import("./pages/ManageItems/ManageItems.jsx"));
const ManagePromos = lazy(() => import("./pages/ManagePromos/ManagePromos.jsx"));
const ManageSettings = lazy(() => import("./pages/ManageSettings/ManageSettings.jsx"));
const Explore = lazy(() => import("./pages/Explore/Explore.jsx"));
const Login = lazy(() => import("./pages/Login/Login.jsx"));
const OrderHistory = lazy(() => import("./pages/OrderHistory/OrderHistory.jsx"));
const NotFound = lazy(() => import("./pages/NotFound/NotFound.jsx"));
const AiChatbotFloating = lazy(() => import("./components/AiChatbot/AiChatbotFloating.jsx"));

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
  const showFloatingChat = Boolean(auth?.token) && location.pathname !== "/login" && location.pathname !== "/dashboard";

  return (
    <div>
      {location.pathname !== "/login" && <Menubar />}
      <Toaster position="top-right" />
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
          path="/settings"
          element={<ProtectedRoute element={<ManageSettings />} allowedRoles={["ROLE_ADMIN"]} />}
        />

        <Route path="/login" element={<LoginRoute element={<Login />} />} />
        <Route path="/" element={<Navigate to="/login" replace />} />
        <Route path="*" element={<NotFound />} />
      </Routes>
      {showFloatingChat && <AiChatbotFloating />}
      </Suspense>
    </div>
  );
};

export default App;
