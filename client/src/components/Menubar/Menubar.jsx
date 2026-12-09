import { assets } from "../../assets/assets";
import { Link, useLocation, useNavigate } from "react-router-dom";
import "./Menubar.css";
import { useContext, useEffect, useState } from "react";
import { AppContext } from "../../context/AppContext";
import { LANGUAGES } from "../../i18n/translations";
import { fetchAiAnomalies } from "../../service/AiService";
import {
  countUnreadNotifications,
  markAllNotificationsSeen as persistAllSeen,
  markNotificationSeen as persistNotificationSeen,
  notificationKey,
  readSeenNotifications,
  SEEN_NOTIFICATIONS_KEY,
} from "../../service/notificationReadState.js";

const Menubar = () => {
  const { setAuthData, auth, storeSettings, language, setLanguage, t } = useContext(AppContext);
  const [notifications, setNotifications] = useState([]);
  const [seenNotifications, setSeenNotifications] = useState(readSeenNotifications);
  const navigate = useNavigate();
  const location = useLocation();

  const logout = () => {
    localStorage.removeItem("token");
    localStorage.removeItem("role");
    setAuthData(null, null);
    navigate("/login");
  };

  const isActive = (path) => location.pathname === path;
  const isAdmin = auth.role === "ROLE_ADMIN";
  const isAdminSection = ["/items", "/category", "/promos", "/users", "/settings"].includes(location.pathname);
  const notificationTitle = "Store Notifications";
  const unreadCount = countUnreadNotifications(notifications, seenNotifications);

  const markNotificationSeen = (key) => {
    setSeenNotifications((current) => {
      return persistNotificationSeen(current, key);
    });
  };

  const markAllNotificationsSeen = () => {
    setSeenNotifications((current) => {
      return persistAllSeen(current, notifications);
    });
  };

  useEffect(() => {
    const syncSeenNotifications = (event) => {
      if (event.key === SEEN_NOTIFICATIONS_KEY) setSeenNotifications(readSeenNotifications());
    };
    window.addEventListener("storage", syncSeenNotifications);
    return () => window.removeEventListener("storage", syncSeenNotifications);
  }, []);

  useEffect(() => {
    let active = true;
    const refreshNotifications = async () => {
      try {
        const response = await fetchAiAnomalies();
        if (active) setNotifications(Array.isArray(response.data?.alerts) ? response.data.alerts : []);
      } catch {
        // Keep the last known notification list if the API is temporarily unavailable.
      }
    };

    refreshNotifications();
    const intervalId = window.setInterval(refreshNotifications, 30_000);
    return () => {
      active = false;
      window.clearInterval(intervalId);
    };
  }, [location.pathname]);

  return (
    <nav className="navbar navbar-expand-lg navbar-dark bg-dark px-3">
      <Link className="navbar-brand d-flex align-items-center gap-2 me-2" to="/dashboard">
        <img
          src={storeSettings?.logoUrl || assets.logo}
          alt="Logo"
          width="34"
          height="34"
          className="rounded object-fit-cover border border-warning border-opacity-50"
          onError={(e) => {
            e.currentTarget.src = assets.logo;
          }}
        />
        <span
          className="fw-bold text-warning text-truncate"
          style={{ fontSize: "0.95rem", maxWidth: "145px" }}
          title={storeSettings?.shopName || "Retail POS"}
        >
          {storeSettings?.shopName || "Retail POS"}
        </span>
      </Link>
      <button
        className="navbar-toggler"
        type="button"
        data-bs-toggle="collapse"
        data-bs-target="#navbarNav"
        aria-controls="navbarNav"
        aria-expanded="false"
        aria-label="Toggle navigation"
      >
        <span className="navbar-toggler-icon"></span>
      </button>
      <div className="collapse navbar-collapse" id="navbarNav">
        <ul className="navbar-nav me-auto mb-2 mb-lg-0 align-items-lg-center flex-lg-nowrap">
          <li className="nav-item">
            <Link className={`nav-link ${isActive("/dashboard") ? "fw-bold text-warning bg-warning bg-opacity-10" : ""}`} to="/dashboard">
              {t("nav_dashboard")}
            </Link>
          </li>
          <li className="nav-item">
            <Link className={`nav-link ${isActive("/explore") ? "fw-bold text-warning bg-warning bg-opacity-10" : ""}`} to="/explore">
              {t("nav_pos")}
            </Link>
          </li>

          {isAdmin && (
            <li className="nav-item dropdown">
              <button
                className={`nav-link dropdown-toggle border-0 bg-transparent ${isAdminSection ? "fw-bold text-warning bg-warning bg-opacity-10" : ""}`}
                type="button"
                data-bs-toggle="dropdown"
                aria-expanded="false"
              >
                Manage
              </button>
              <ul className="dropdown-menu dropdown-menu-dark shadow border-secondary">
                <li><Link className="dropdown-item" to="/items">{t("nav_items")}</Link></li>
                <li><Link className="dropdown-item" to="/category">{t("nav_categories")}</Link></li>
                <li><Link className="dropdown-item" to="/promos">{t("nav_promos")}</Link></li>
                <li><Link className="dropdown-item" to="/users">{t("nav_users")}</Link></li>
                <li><hr className="dropdown-divider border-secondary" /></li>
                <li><Link className="dropdown-item" to="/settings">{t("nav_settings")}</Link></li>
              </ul>
            </li>
          )}

          <li className="nav-item">
            <Link className={`nav-link ${isActive("/orders") ? "fw-bold text-warning bg-warning bg-opacity-10" : ""}`} to="/orders">
              {t("nav_orders")}
            </Link>
          </li>
        </ul>

        <ul className="navbar-nav ms-auto align-items-center flex-row gap-2">
          <li className="nav-item dropdown">
            <button
              className="nav-link dropdown-toggle d-flex align-items-center gap-1 border-0 bg-transparent"
              id="stockNotificationsDropdown"
              type="button"
              data-bs-toggle="dropdown"
              aria-expanded="false"
              aria-label={`${notificationTitle}: ${unreadCount} new alerts`}
            >
              <i className="bi bi-bell-fill text-warning"></i>
              <span>{notificationTitle}</span>
              <span className={`badge ${unreadCount > 0 ? "bg-danger" : "bg-secondary"}`}>
                {unreadCount}
              </span>
            </button>
            <ul className="dropdown-menu dropdown-menu-dark dropdown-menu-end shadow border-secondary" aria-labelledby="stockNotificationsDropdown">
              <li className="d-flex align-items-center justify-content-between px-3 py-2">
                <h6 className="dropdown-header text-warning p-0 m-0">{notificationTitle}</h6>
                {unreadCount > 0 && (
                  <button type="button" className="btn btn-sm btn-link text-info p-0" onClick={markAllNotificationsSeen}>
                    Mark all seen
                  </button>
                )}
              </li>
              {notifications.length === 0 ? (
                <li><span className="dropdown-item-text small text-light text-opacity-75">No stock or sales alerts.</span></li>
              ) : (
                <>
                  {notifications.slice(0, 6).map((item) => {
                    const isCritical = item.severity === "HIGH";
                    const key = notificationKey(item);
                    const isSeen = seenNotifications.has(key);
                    return (
                      <li key={key}>
                        <button
                          type="button"
                          className={`dropdown-item small text-wrap text-start py-2 ${isSeen ? "opacity-50" : ""}`}
                          onClick={() => markNotificationSeen(key)}
                          aria-pressed={isSeen}
                          title={isSeen ? "Seen" : "Mark as seen"}
                        >
                          <strong className={isSeen ? "text-secondary" : isCritical ? "text-danger" : "text-warning"}>{item.title}</strong>
                          <span className="d-block text-light text-opacity-75">{item.detail}</span>
                        </button>
                      </li>
                    );
                  })}
                  {notifications.length > 6 && (
                    <li><span className="dropdown-item-text small text-light text-opacity-75">+{notifications.length - 6} more alerts</span></li>
                  )}
                </>
              )}
            </ul>
          </li>

          {/* Global Language Switcher */}
          <li className="nav-item">
            <select
              className="form-select form-select-sm bg-dark text-light border-secondary"
              style={{ width: "auto", fontSize: "0.76rem" }}
              value={language}
              onChange={(e) => setLanguage(e.target.value)}
              title="App & AI Language"
            >
              {LANGUAGES.map((lang) => (
                <option key={lang.code} value={lang.code}>
                  🌐 {lang.nativeLabel}
                </option>
              ))}
            </select>
          </li>

          <li className="nav-item">
            <span className={`badge ${isAdmin ? "bg-warning text-dark" : "bg-info text-dark"}`}>
              {isAdmin ? "ADMIN" : "CASHIER"}
            </span>
          </li>

          <li className="nav-item dropdown">
            <a
              href="#"
              className="nav-link dropdown-toggle d-flex align-items-center gap-1 p-1"
              id="navbarDropdown"
              role="button"
              data-bs-toggle="dropdown"
              aria-expanded="false"
            >
              <span
                className="d-inline-flex align-items-center justify-content-center rounded-circle bg-secondary bg-opacity-50 border border-secondary text-warning"
                style={{ width: "32px", height: "32px" }}
              >
                <i className="bi bi-person-fill"></i>
              </span>
            </a>
            <ul className="dropdown-menu dropdown-menu-dark dropdown-menu-end shadow border-secondary" aria-labelledby="navbarDropdown">
              <li>
                <span className="dropdown-item-text text-warning small fw-semibold">
                  <i className="bi bi-shield-check me-2"></i>
                  Role: {isAdmin ? "Admin" : "Cashier"}
                </span>
              </li>
              {isAdmin && (
                <>
                  <li>
                    <Link className="dropdown-item small" to="/settings">
                      <i className="bi bi-shop me-2 text-info"></i>
                      {t("nav_shop_settings")}
                    </Link>
                  </li>
                  <li>
                    <Link className="dropdown-item small" to="/promos">
                      <i className="bi bi-journal-text me-2 text-warning"></i>
                      {t("nav_activity_promos")}
                    </Link>
                  </li>
                </>
              )}
              <li><hr className="dropdown-divider border-secondary" /></li>
              <li>
                <button type="button" className="dropdown-item small text-danger" onClick={logout}>
                  <i className="bi bi-box-arrow-right me-2"></i>
                  {t("nav_logout")}
                </button>
              </li>
            </ul>
          </li>
        </ul>
      </div>
    </nav>
  );
};

export default Menubar;
