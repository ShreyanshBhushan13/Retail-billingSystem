import { useContext, useState } from "react";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import { changeOwnPassword } from "../../service/AuthService";
import { translateAuthScreen } from "../../i18n/authScreenTranslations";

const EMPTY_FORM = { currentPassword: "", newPassword: "", confirmPassword: "" };

const ChangePasswordModal = ({ open, onClose, isAdmin = false }) => {
  const { t, language } = useContext(AppContext);
  const tx = (key) => translateAuthScreen(language, key);
  const [form, setForm] = useState(EMPTY_FORM);
  const [saving, setSaving] = useState(false);
  const [showPasswords, setShowPasswords] = useState(false);

  if (!open) return null;

  const handleClose = () => {
    if (saving) return;
    setForm(EMPTY_FORM);
    setShowPasswords(false);
    onClose();
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    if (form.newPassword !== form.confirmPassword) {
      toast.error(tx("password_mismatch_notice"));
      return;
    }
    setSaving(true);
    try {
      await changeOwnPassword({
        currentPassword: isAdmin ? "" : form.currentPassword,
        newPassword: form.newPassword,
      });
      toast.success(tx("password_changed_notice"));
      setForm(EMPTY_FORM);
      setShowPasswords(false);
      onClose();
    } catch (error) {
      if (!error.response) {
        toast.error("Could not reach the billing server. Check that the backend is running, then try again.");
      } else {
        toast.error(error.response?.data?.message || "Could not change password");
      }
    } finally {
      setSaving(false);
    }
  };

  return (
    <div
      className="receipt-popup-overlay text-dark"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) handleClose();
      }}
    >
      <section
        className="receipt-popup p-4"
        role="dialog"
        aria-modal="true"
        aria-labelledby="change-password-title"
        style={{ maxWidth: 460 }}
      >
        <div className="d-flex justify-content-between align-items-center mb-3">
          <h2 id="change-password-title" className="h5 mb-0">{tx("change_password_title")}</h2>
          <button
            type="button"
            className="btn-close"
            aria-label="Close"
            disabled={saving}
            onClick={handleClose}
          />
        </div>
        <form onSubmit={handleSubmit}>
          {!isAdmin && <>
            <label htmlFor="current-password" className="form-label">
              {t("login_password")}
            </label>
            <input
              id="current-password"
              type={showPasswords ? "text" : "password"}
              className="form-control mb-2"
              placeholder={tx("password_placeholder")}
              autoComplete="current-password"
              minLength={8}
              required
              value={form.currentPassword}
              onChange={(event) =>
                setForm((current) => ({ ...current, currentPassword: event.target.value }))
              }
            />
          </>}
          <label htmlFor="new-password" className="form-label">
            {t("auth_new_password")}
          </label>
          <input
            id="new-password"
            type={showPasswords ? "text" : "password"}
            className="form-control mb-2"
            placeholder={tx("new_password_placeholder")}
            autoComplete="new-password"
            minLength={8}
            maxLength={64}
            required
            value={form.newPassword}
            onChange={(event) =>
              setForm((current) => ({ ...current, newPassword: event.target.value }))
            }
          />
          <label htmlFor="confirm-password" className="form-label">
            {tx("confirm_new_password")}
          </label>
          <input
            id="confirm-password"
            type={showPasswords ? "text" : "password"}
            className="form-control mb-2"
            placeholder={tx("confirm_password_placeholder")}
            autoComplete="new-password"
            minLength={8}
            maxLength={64}
            required
            value={form.confirmPassword}
            onChange={(event) =>
              setForm((current) => ({ ...current, confirmPassword: event.target.value }))
            }
          />
          <div className="d-flex justify-content-end align-items-center mb-3">
            <div className="form-check mb-0">
              <input
                className="form-check-input"
                type="checkbox"
                id="show-change-passwords"
                checked={showPasswords}
                onChange={(event) => setShowPasswords(event.target.checked)}
              />
              <label className="form-check-label small" htmlFor="show-change-passwords">
                {t("auth_show_password")}
              </label>
            </div>
          </div>
          <div className="d-flex justify-content-end gap-2">
            <button
              type="button"
              className="btn btn-outline-secondary"
              onClick={handleClose}
              disabled={saving}
            >
              {t("common_cancel")}
            </button>
            <button type="submit" className="btn btn-warning" disabled={saving}>
              {saving ? t("common_loading") : tx("change_password_title")}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
};

export default ChangePasswordModal;
