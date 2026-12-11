import { useContext, useState } from "react";
import toast from "react-hot-toast";
import ConfirmDialog from "../ConfirmDialog/ConfirmDialog";
import ChangePasswordModal from "../ChangePasswordModal/ChangePasswordModal";
import { createCashier, deleteUser, resetUserPassword, updateUserAccess, updateUserRole } from "../../service/UserService";
import { AppContext } from "../../context/AppContext";

const CASHIER_EMAIL_PATTERN = /^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$/;

const getJwtSubject = (token) => {
  try {
    if (!token) return "";
    const [, payload] = token.split(".");
    if (!payload) return "";
    const normalized = payload.replace(/-/g, "+").replace(/_/g, "/");
    return (JSON.parse(atob(normalized)).sub || "").toLowerCase();
  } catch {
    return "";
  }
};

const generateTempPassword = () => {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789@#";
  const bytes = new Uint32Array(10);
  globalThis.crypto.getRandomValues(bytes);
  return `HK-${Array.from(bytes, (n) => chars[n % chars.length]).join("")}`;
};

const copyLoginDetails = async (email, password) => {
  try {
    await navigator.clipboard.writeText(`Email: ${email}\nPassword: ${password}`);
    toast.success("Login email and password copied");
  } catch {
    toast.error("Clipboard unavailable — copy the password manually");
  }
};

const UsersList = ({ users, setUsers }) => {
  const { auth, t } = useContext(AppContext);
  const currentUserEmail = getJwtSubject(auth?.token);
  const [searchTerm, setSearchTerm] = useState("");
  const [deleteTarget, setDeleteTarget] = useState(null);
  const [passwordTarget, setPasswordTarget] = useState(null);
  const [temporaryPassword, setTemporaryPassword] = useState("");
  const [showResetPassword, setShowResetPassword] = useState(false);
  const [changeOwnOpen, setChangeOwnOpen] = useState(false);
  const [sessionPasswords, setSessionPasswords] = useState({});
  const [revealedIds, setRevealedIds] = useState({});
  const [busy, setBusy] = useState(false);
  const [creatingCashier, setCreatingCashier] = useState(false);
  const [showCashierPassword, setShowCashierPassword] = useState(false);
  const [cashier, setCashier] = useState({ name: "", email: "", password: "" });

  const handleCreateCashier = async (event) => {
    event.preventDefault();
    const normalizedEmail = cashier.email.trim().toLowerCase();
    if (!CASHIER_EMAIL_PATTERN.test(normalizedEmail)) {
      toast.error("Enter a valid email address, such as name@example.com");
      document.getElementById("cashier-email")?.focus();
      return;
    }
    const createdPassword = cashier.password;
    setCreatingCashier(true);
    try {
      const response = await createCashier({
        ...cashier,
        name: cashier.name.trim(),
        email: normalizedEmail,
      });
      setUsers((current) => [response.data, ...current]);
      setSessionPasswords((current) => ({ ...current, [response.data.userId]: createdPassword }));
      setRevealedIds((current) => ({ ...current, [response.data.userId]: true }));
      setCashier({ name: "", email: "", password: "" });
      setShowCashierPassword(false);
      toast.success(t("cashier_created"));
    } catch (error) {
      toast.error(error.response?.data?.message || t("cashier_create_error"));
    } finally {
      setCreatingCashier(false);
    }
  };

  const filteredUsers = users.filter((user) =>
    `${user.name || ""} ${user.email || ""} ${user.userId || ""}`.toLowerCase().includes(searchTerm.toLowerCase())
  );

  const handleDelete = async () => {
    if (!deleteTarget) return;
    setBusy(true);
    try {
      await deleteUser(deleteTarget.userId);
      setUsers((prev) => prev.filter((user) => user.userId !== deleteTarget.userId));
      toast.success(t("role_deleted"));
      setDeleteTarget(null);
    } catch (error) {
      toast.error(error.response?.data?.message || t("role_delete_error"));
    } finally {
      setBusy(false);
    }
  };

  const handleToggleRole = async (user) => {
    const role = user.role === "ROLE_ADMIN" ? "ROLE_USER" : "ROLE_ADMIN";
    try {
      const response = await updateUserRole(user.userId, role);
      setUsers((prev) => prev.map((entry) => entry.userId === user.userId ? response.data : entry));
      toast.success(t(role === "ROLE_ADMIN" ? "role_is_admin" : "role_is_cashier").replace("{name}", user.name));
    } catch (error) {
      toast.error(error.response?.data?.message || t("role_role_error"));
    }
  };

  const handleAccess = async (user, approved) => {
    try {
      const response = await updateUserAccess(user.userId, approved);
      setUsers((prev) => prev.map((entry) => entry.userId === user.userId ? response.data : entry));
      toast.success(t(approved ? "role_access_granted" : "role_access_revoked"));
    } catch (error) {
      toast.error(error.response?.data?.message || t("role_access_error"));
    }
  };

  const handlePasswordReset = async (event) => {
    event.preventDefault();
    if (!passwordTarget) return;
    setBusy(true);
    try {
      await resetUserPassword(passwordTarget.userId, temporaryPassword);
      setSessionPasswords((current) => ({ ...current, [passwordTarget.userId]: temporaryPassword }));
      setRevealedIds((current) => ({ ...current, [passwordTarget.userId]: true }));
      toast.success(`Password reset for ${passwordTarget.name}. You can copy it directly from their card.`);
      setPasswordTarget(null);
      setTemporaryPassword("");
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not reset cashier password");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="users-list">
      <form className="card bg-dark border-secondary p-3 mb-4 me-2" onSubmit={handleCreateCashier}>
        <h3 className="h5 text-light">{t("cashier_add_title")}</h3>
        <div className="row g-2 align-items-end">
          <div className="col-md-4">
            <label htmlFor="cashier-name" className="form-label text-light">{t("cashier_name")}</label>
            <input id="cashier-name" className="form-control" value={cashier.name} onChange={(event) => setCashier((current) => ({ ...current, name: event.target.value }))} required minLength={2} maxLength={100} autoComplete="name" />
          </div>
          <div className="col-md-4">
            <label htmlFor="cashier-email" className="form-label text-light">{t("cashier_email")}</label>
            <input id="cashier-email" type="email" className="form-control" value={cashier.email} onChange={(event) => setCashier((current) => ({ ...current, email: event.target.value }))} required maxLength={190} pattern={CASHIER_EMAIL_PATTERN.source} title="Enter a valid address, such as name@example.com" autoComplete="email" autoCapitalize="none" spellCheck="false" />
          </div>
          <div className="col-md-4">
            <label htmlFor="cashier-password" className="form-label text-light">{t("cashier_password")}</label>
            <input id="cashier-password" type={showCashierPassword ? "text" : "password"} className="form-control" value={cashier.password} onChange={(event) => setCashier((current) => ({ ...current, password: event.target.value }))} required minLength={8} maxLength={64} autoComplete="new-password" />
          </div>
          <div className="col-12 d-flex justify-content-between align-items-center flex-wrap gap-2">
            <div>
              <div className="form-text text-secondary">{t("cashier_password_hint")}</div>
              <div className="form-check mt-1">
                <input className="form-check-input" type="checkbox" id="show-cashier-password" checked={showCashierPassword} onChange={(event) => setShowCashierPassword(event.target.checked)} />
                <label className="form-check-label small text-light" htmlFor="show-cashier-password">{t("cashier_show_password")}</label>
              </div>
            </div>
            <button type="submit" className="btn btn-warning" disabled={creatingCashier}>
              {creatingCashier ? t("cashier_creating") : t("cashier_create")}
            </button>
          </div>
        </div>
      </form>
      <div className="row pe-2">
        <div className="input-group mb-3">
          <input type="search" id="keyword" placeholder={t("role_search")} className="form-control" onChange={(event) => setSearchTerm(event.target.value)} value={searchTerm} />
          <span className="input-group-text bg-warning"><i className="bi bi-search" aria-hidden="true"></i></span>
        </div>
      </div>

      <div className="row g-3 pe-2">
        {filteredUsers.map((user) => {
          const active = user.accessApproved;
          const status = active ? t("role_allowed") : t("role_waiting");
          const isSelf = currentUserEmail && (user.email || "").toLowerCase() === currentUserEmail;
          const sessionPass = sessionPasswords[user.userId];
          const isRevealed = Boolean(revealedIds[user.userId]);

          return (
            <div key={user.userId} className="col-12">
              <div className="card p-3 bg-dark border-secondary">
                <div className="d-flex align-items-center justify-content-between flex-wrap gap-3">
                  <div className="flex-grow-1">
                    <h5 className="mb-1 text-white d-flex align-items-center flex-wrap gap-2">
                      <span>{user.name}</span>
                      <span className={`badge ${user.role === "ROLE_ADMIN" ? "bg-warning text-dark" : "bg-info text-dark"}`}>
                        {user.role === "ROLE_ADMIN" ? t("role_admin").toUpperCase() : t("role_cashier").toUpperCase()}
                      </span>
                      {isSelf && <span className="badge bg-secondary text-light">You</span>}
                    </h5>
                    <p className="mb-1 text-light">{user.email}</p>
                    <span className={`badge mt-1 ${active ? "bg-success" : "bg-secondary"}`}>{status}</span>
                    {sessionPass && (
                      <div className="mt-2 d-inline-flex align-items-center flex-wrap gap-2 px-2 py-1 rounded bg-black border border-info border-opacity-50 small">
                        <span className="text-info fw-semibold">New password (this session):</span>
                        <code className="text-warning user-select-all">
                          {isRevealed ? sessionPass : "•".repeat(Math.min(12, sessionPass.length))}
                        </code>
                        <button
                          type="button"
                          className="btn btn-sm btn-link text-light p-0 text-decoration-none"
                          onClick={() => setRevealedIds((current) => ({ ...current, [user.userId]: !isRevealed }))}
                        >
                          {isRevealed ? "Hide" : "Show"}
                        </button>
                        <button
                          type="button"
                          className="btn btn-sm btn-outline-info py-0 px-2"
                          onClick={() => copyLoginDetails(user.email, sessionPass)}
                        >
                          Copy login
                        </button>
                      </div>
                    )}
                  </div>
                  <div className="d-flex flex-wrap gap-2">
                    <button
                      type="button"
                      className={`btn btn-sm ${user.accessApproved ? "btn-outline-warning" : "btn-success"}`}
                      disabled={isSelf}
                      title={isSelf ? "You cannot revoke access from your own signed-in Admin account" : undefined}
                      onClick={() => handleAccess(user, !user.accessApproved)}
                    >
                      {user.accessApproved ? t("role_revoke") : t("role_grant")}
                    </button>
                    <button
                      type="button"
                      className="btn btn-outline-warning btn-sm"
                      disabled={isSelf}
                      title={isSelf ? "You cannot demote your own signed-in Admin account" : undefined}
                      onClick={() => handleToggleRole(user)}
                    >
                      {user.role === "ROLE_ADMIN" ? t("role_set_cashier") : t("role_set_admin")}
                    </button>
                    {user.role === "ROLE_USER" && (
                      <button
                        type="button"
                        className="btn btn-outline-info btn-sm"
                        onClick={() => {
                          setPasswordTarget(user);
                          setTemporaryPassword("");
                          setShowResetPassword(false);
                        }}
                      >
                        Reset password
                      </button>
                    )}
                    {isSelf && (
                      <button
                        type="button"
                        className="btn btn-outline-info btn-sm"
                        onClick={() => setChangeOwnOpen(true)}
                      >
                        Change password
                      </button>
                    )}
                    <button
                      type="button"
                      className="btn btn-outline-danger btn-sm"
                      disabled={isSelf}
                      title={isSelf ? "You cannot delete your own signed-in Admin account" : undefined}
                      aria-label={`${t("role_remove")} ${user.name}`}
                      onClick={() => setDeleteTarget(user)}
                    >
                      <i className="bi bi-trash" aria-hidden="true"></i>
                    </button>
                  </div>
                </div>
              </div>
            </div>
          );
        })}
        {!filteredUsers.length && <div className="col-12 text-center text-secondary py-4">{t("role_no_users")}</div>}
      </div>

      <ChangePasswordModal open={changeOwnOpen} onClose={() => setChangeOwnOpen(false)} />

      {deleteTarget && (
        <ConfirmDialog
          title={t("role_remove_title")}
          message={t("role_remove_message").replace("{email}", deleteTarget.email)}
          confirmLabel={t("role_remove")}
          cancelLabel={t("common_cancel")}
          busyLabel={t("common_remove_busy")}
          busy={busy}
          onConfirm={handleDelete}
          onCancel={() => !busy && setDeleteTarget(null)}
        />
      )}

      {passwordTarget && (
        <div className="receipt-popup-overlay text-dark" role="presentation">
          <section className="receipt-popup p-4" role="dialog" aria-modal="true" aria-labelledby="cashier-password-title" style={{ maxWidth: 440 }}>
            <h2 id="cashier-password-title" className="h5">Reset password for {passwordTarget.name}</h2>
            <p className="small text-secondary">Set a temporary password and share it with the cashier securely.</p>
            <form onSubmit={handlePasswordReset}>
              <label htmlFor="cashier-reset-password" className="form-label">Temporary password</label>
              <div className="input-group mb-2">
                <input id="cashier-reset-password" type={showResetPassword ? "text" : "password"} className="form-control" value={temporaryPassword} onChange={(event) => setTemporaryPassword(event.target.value)} minLength={8} maxLength={64} autoComplete="new-password" required autoFocus />
                <button
                  type="button"
                  className="btn btn-outline-secondary"
                  onClick={() => {
                    setTemporaryPassword(generateTempPassword());
                    setShowResetPassword(true);
                  }}
                >
                  Generate
                </button>
              </div>
              <div className="d-flex justify-content-between align-items-center mb-3">
                <span className="small text-secondary">8 to 64 characters</span>
                <div className="form-check mb-0">
                  <input className="form-check-input" type="checkbox" id="show-cashier-reset-password" checked={showResetPassword} onChange={(event) => setShowResetPassword(event.target.checked)} />
                  <label className="form-check-label small" htmlFor="show-cashier-reset-password">{t("auth_show_password")}</label>
                </div>
              </div>
              <div className="d-flex justify-content-end gap-2"><button type="button" className="btn btn-outline-secondary" disabled={busy} onClick={() => setPasswordTarget(null)}>Cancel</button><button className="btn btn-warning" type="submit" disabled={busy}>{busy ? "Resetting…" : "Reset password"}</button></div>
            </form>
          </section>
        </div>
      )}
    </div>
  );
};

export default UsersList;
