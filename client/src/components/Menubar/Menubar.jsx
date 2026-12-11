import { assets } from "../../assets/assets";
import { Link, useLocation, useNavigate } from "react-router-dom";
import "./Menubar.css";
import { useContext, useEffect, useState } from "react";
import { AppContext } from "../../context/AppContext";
import { LANGUAGES } from "../../i18n/translations";
import { fetchAiAnomalies } from "../../service/AiService";
import { updateItemStock } from "../../service/ItemService";
import { fetchRecentCashierLogins } from "../../service/UserService";
import toast from "react-hot-toast";
import ChangePasswordModal from "../ChangePasswordModal/ChangePasswordModal";
import {
  countUnreadNotifications,
  DISMISSED_NOTIFICATIONS_KEY,
  dismissNotification as persistNotificationDismissed,
  dismissNotifications as persistManyDismissed,
  markAllNotificationsSeen as persistAllSeen,
  markNotificationSeen as persistNotificationSeen,
  notificationKey,
  readDismissedNotifications,
  readSeenNotifications,
  SEEN_NOTIFICATIONS_KEY,
} from "../../service/notificationReadState.js";

const MAX_BELL_NOTIFICATIONS = 6;

const getNotificationMeta = (item) => {
  if (item.type === "cashier-login") {
    return {
      icon: "bi-person-check-fill",
      toneClass: "is-login",
      label: "Cashier Sign-In",
    };
  }
  if (item.type === "STOCK_UPDATED") {
    return {
      icon: "bi-box2-heart-fill",
      toneClass: "is-restock",
      label: "Stock Update",
    };
  }
  if (item.severity === "HIGH") {
    return {
      icon: "bi-exclamation-triangle-fill",
      toneClass: "is-danger",
      label: "Critical Stock",
    };
  }
  return {
    icon: "bi-box-seam-fill",
    toneClass: "is-warning",
    label: "Low Stock",
  };
};

const Menubar = () => {
  const { setAuthData, auth, storeSettings, language, setLanguage, itemsData, refreshCatalog, t } = useContext(AppContext);
  const [restockingItemId, setRestockingItemId] = useState(null);
  const [anomalyNotifications, setAnomalyNotifications] = useState([]);
  const [cashierLoginNotifications, setCashierLoginNotifications] = useState([]);
  const [seenNotifications, setSeenNotifications] = useState(readSeenNotifications);
  const [dismissedNotifications, setDismissedNotifications] = useState(readDismissedNotifications);
  const [changePasswordOpen, setChangePasswordOpen] = useState(false);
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
  const allNotifications = [
    ...(isAdmin && auth.token ? cashierLoginNotifications : []),
    ...anomalyNotifications,
  ];
  const visibleNotifications = allNotifications.filter(
    (item) => !dismissedNotifications.has(notificationKey(item))
  );
  const displayedNotifications = visibleNotifications.slice(0, MAX_BELL_NOTIFICATIONS);
  const notificationTitle = t("notifications_title");
  const unreadCount = countUnreadNotifications(visibleNotifications, seenNotifications, dismissedNotifications);

  const markNotificationSeen = (key) => {
    setSeenNotifications((current) => persistNotificationSeen(current, key));
  };

  const markAllNotificationsSeen = () => {
    setSeenNotifications((current) => persistAllSeen(current, visibleNotifications));
  };

  const handleDismissNotification = (event, key) => {
    event.stopPropagation();
    setDismissedNotifications((current) => persistNotificationDismissed(current, key));
    setSeenNotifications((current) => persistNotificationSeen(current, key));
  };

  const handleClearReadNotifications = () => {
    const readKeys = visibleNotifications
      .map(notificationKey)
      .filter((key) => seenNotifications.has(key));
    if (!readKeys.length) return;
    setDismissedNotifications((current) => persistManyDismissed(current, readKeys));
  };

  const handleQuickRestockFromNotification = async (event, item) => {
    event.stopPropagation();
    if (!isAdmin || !item?.itemId) return;
    setRestockingItemId(item.itemId);
    try {
      const catalogItem = itemsData.find((candidate) => candidate.itemId === item.itemId);
      const nextStock = (Number(catalogItem?.stockQuantity) || 0) + 10;
      await updateItemStock(item.itemId, nextStock, catalogItem?.lowStockThreshold ?? 5);
      await refreshCatalog();
      setAnomalyNotifications((prev) => prev.filter((n) => n.itemId !== item.itemId || n.type !== item.type));
      toast.success(`Restocked ${catalogItem?.name || "item"} (+10 → ${nextStock})`);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not restock item");
    } finally {
      setRestockingItemId(null);
    }
  };

  useEffect(() => {
    const syncSeenNotifications = (event) => {
      if (event.key === SEEN_NOTIFICATIONS_KEY) setSeenNotifications(readSeenNotifications());
      if (event.key === DISMISSED_NOTIFICATIONS_KEY) setDismissedNotifications(readDismissedNotifications());
    };
    window.addEventListener("storage", syncSeenNotifications);
    return () => window.removeEventListener("storage", syncSeenNotifications);
  }, []);

  useEffect(() => {
    let active = true;
    const refreshNotifications = async () => {
      try {
        const response = await fetchAiAnomalies();
        if (!active) return;
        const alerts = Array.isArray(response.data?.alerts) ? response.data.alerts : [];
        const stockUpdates = Array.isArray(response.data?.stockUpdates) ? response.data.stockUpdates : [];
        setAnomalyNotifications([...alerts, ...stockUpdates]);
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

  useEffect(() => {
    if (!isAdmin || !auth.token) return undefined;
    let active = true;

    const refreshCashierLogins = async () => {
      try {
        const response = await fetchRecentCashierLogins();
        if (!active) return;
        const rows = Array.isArray(response.data) ? response.data : [];
        const cutoffMs = Date.now() - 24 * 60 * 60 * 1000;
        const recentRows = rows.filter(
          (row) => !row.createdAt || new Date(row.createdAt).getTime() >= cutoffMs
        );
        const latestByCashier = new Map();
        for (const row of recentRows) {
          const emailKey = (row.actorEmail || "cashier").toLowerCase();
          const existing = latestByCashier.get(emailKey);
          if (!existing) {
            latestByCashier.set(emailKey, { latest: row, count: 1 });
          } else {
            existing.count += 1;
          }
        }
        setCashierLoginNotifications(
          Array.from(latestByCashier.values())
            .slice(0, 2)
            .map(({ latest, count }) => ({
              type: "cashier-login",
              itemId: latest.id,
              severity: "INFO",
              title: `${latest.actorEmail || "Store cashier"} signed in`,
              detail: `${latest.createdAt ? new Date(latest.createdAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }) : "Recent"}${count > 1 ? ` • ${count} logins today` : ""}`,
            }))
        );
      } catch {
        // A failed audit poll should not interfere with cashier/admin sign-in or other notifications.
      }
    };

    refreshCashierLogins();
    const intervalId = window.setInterval(refreshCashierLogins, 10_000);
    return () => { active = false; window.clearInterval(intervalId); };
  }, [auth.token, isAdmin]);

  return (
    <>
    <nav className="navbar navbar-expand-lg navbar-dark bg-dark px-3">
      <Link
        className="navbar-brand d-flex align-items-center me-3 py-1"
        to="/dashboard"
        title="HisabKitab — Smart Billing. Smarter Business."
      >
        <span className="bg-white rounded-2 px-2 py-1 d-inline-flex align-items-center shadow-sm">
          <img
            src={assets.brandLogo}
            alt="HisabKitab"
            style={{ height: "30px", width: "auto", objectFit: "contain", display: "block" }}
          />
        </span>
      </Link>
      <button
        className="navbar-toggler"
        type="button"
        data-bs-toggle="collapse"
        data-bs-target="#navbarNav"
        aria-controls="navbarNav"
        aria-expanded="false"
        aria-label={t("nav_toggle")}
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
                {t("nav_manage")}
              </button>
              <ul className="dropdown-menu dropdown-menu-dark shadow border-secondary">
                <li><Link className="dropdown-item" to="/items">{t("nav_items")}</Link></li>
                <li>
                  <Link className="dropdown-item" to="/items?view=ai">
                    <i className="bi bi-stars me-2 text-info" aria-hidden="true"></i>
                    {t("nav_ai_inventory")}
                  </Link>
                </li>
                <li><Link className="dropdown-item" to="/items?view=reports"><i className="bi bi-bar-chart-line me-2 text-warning" aria-hidden="true"></i>{t("nav_inventory_reports")}</Link></li>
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
          <li className="nav-item">
            <Link className={`nav-link ${isActive("/forecast") ? "fw-bold text-warning bg-warning bg-opacity-10" : ""}`} to="/forecast">
              <i className="bi bi-graph-up-arrow me-1" aria-hidden="true"></i>{t("nav_forecast")}
            </Link>
          </li>
        </ul>

        <ul className="navbar-nav ms-auto align-items-center flex-row gap-2">
          <li className="nav-item dropdown">
            <button
              className="nav-link yt-bell-btn d-flex align-items-center gap-1 border-0 bg-transparent position-relative"
              id="stockNotificationsDropdown"
              type="button"
              data-bs-toggle="dropdown"
              data-bs-auto-close="outside"
              aria-expanded="false"
              aria-label={`${notificationTitle}: ${t("notifications_aria").replace("{count}", unreadCount)}`}
              title={notificationTitle}
            >
              <i className="bi bi-bell-fill text-warning fs-6"></i>
              {unreadCount > 0 && (
                <span className="yt-bell-badge badge rounded-pill bg-danger">
                  {unreadCount > 9 ? "9+" : unreadCount}
                </span>
              )}
            </button>
            <div className="dropdown-menu dropdown-menu-dark dropdown-menu-end shadow-lg yt-notif-menu p-0" aria-labelledby="stockNotificationsDropdown">
              <div className="yt-notif-header">
                <span className="fw-semibold text-white">Notifications</span>
                <div className="d-flex align-items-center gap-2">
                  {unreadCount > 0 && (
                    <button type="button" className="btn btn-sm btn-link text-info p-0 text-decoration-none" onClick={markAllNotificationsSeen}>
                      Mark all read
                    </button>
                  )}
                  {visibleNotifications.some((n) => seenNotifications.has(notificationKey(n))) && (
                    <button type="button" className="btn btn-sm btn-link text-secondary p-0 text-decoration-none" onClick={handleClearReadNotifications}>
                      Clear read
                    </button>
                  )}
                </div>
              </div>

              {displayedNotifications.length === 0 ? (
                <div className="yt-notif-empty">
                  <i className="bi bi-bell-slash d-block fs-4 mb-1 text-secondary"></i>
                  {t("notifications_none")}
                </div>
              ) : (
                <div className="yt-notif-list">
                  {displayedNotifications.map((item) => {
                    const key = notificationKey(item);
                    const isSeen = seenNotifications.has(key);
                    const meta = getNotificationMeta(item);
                    return (
                      <div
                        key={key}
                        className={`yt-notif-row ${isSeen ? "is-read" : "is-unread"}`}
                        onClick={() => markNotificationSeen(key)}
                        role="button"
                        tabIndex={0}
                        onKeyDown={(e) => {
                          if (e.key === "Enter" || e.key === " ") {
                            e.preventDefault();
                            markNotificationSeen(key);
                          }
                        }}
                      >
                        <span className={`yt-notif-avatar ${meta.toneClass}`} aria-hidden="true">
                          <i className={`bi ${meta.icon}`}></i>
                        </span>
                        <div className="yt-notif-content">
                          <div className="yt-notif-title">{item.title}</div>
                          <div className="yt-notif-detail">{item.detail}</div>
                          {isAdmin && item.itemId && item.type !== "cashier-login" && item.type !== "STOCK_UPDATED" && (
                            <div className="mt-1 d-flex gap-2">
                              <button
                                type="button"
                                className="btn btn-outline-warning btn-sm py-0 px-2"
                                style={{ fontSize: "0.7rem" }}
                                disabled={restockingItemId === item.itemId}
                                onClick={(e) => handleQuickRestockFromNotification(e, item)}
                              >
                                {restockingItemId === item.itemId ? "Restocking..." : "+10 Restock"}
                              </button>
                              <button
                                type="button"
                                className="btn btn-outline-info btn-sm py-0 px-2"
                                style={{ fontSize: "0.7rem" }}
                                onClick={(e) => {
                                  e.stopPropagation();
                                  navigate("/items");
                                }}
                              >
                                Manage Stock
                              </button>
                            </div>
                          )}
                        </div>
                        <div className="yt-notif-meta">
                          {!isSeen && <span className="yt-unread-dot" aria-label="Unread" />}
                          <button
                            type="button"
                            className="yt-dismiss-btn"
                            aria-label="Dismiss notification"
                            title="Dismiss"
                            onClick={(e) => handleDismissNotification(e, key)}
                          >
                            <i className="bi bi-x-lg" aria-hidden="true"></i>
                          </button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              {visibleNotifications.length > MAX_BELL_NOTIFICATIONS && (
                <div className="yt-notif-footer">
                  Showing {MAX_BELL_NOTIFICATIONS} of {visibleNotifications.length} alerts — dismiss or clear read for more
                </div>
              )}
            </div>
          </li>

          {/* Global Language Switcher */}
          <li className="nav-item">
            <select
              className="form-select form-select-sm bg-dark text-light border-secondary"
              style={{ width: "auto", fontSize: "0.76rem" }}
              value={language}
              onChange={(e) => setLanguage(e.target.value)}
              title={t("language_title")}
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
              {isAdmin ? t("role_admin").toUpperCase() : t("role_cashier").toUpperCase()}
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
              {t("role_label")}: {isAdmin ? t("role_admin") : t("role_cashier")}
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
                  {storeSettings && !storeSettings.recoveryCodeConfigured && (
                    <li>
                      <Link className="dropdown-item small text-warning" to="/settings#store-recovery-section">
                        <i className="bi bi-shield-exclamation me-2"></i>
                        Set Store Recovery Code
                      </Link>
                    </li>
                  )}
                </>
              )}
              <li><button type="button" className="dropdown-item small" onClick={() => setChangePasswordOpen(true)}><i className="bi bi-key me-2 text-info"></i>Change password</button></li>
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
    <ChangePasswordModal
      open={changePasswordOpen}
      onClose={() => setChangePasswordOpen(false)}
    />
    </>
  );
};

export default Menubar;
