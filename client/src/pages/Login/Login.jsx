import { useContext, useState } from "react";
import "./Login.css";
import toast from "react-hot-toast";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { AppContext } from "../../context/AppContext";
import { login, resetAdminPasswordWithRecoveryCode } from "../../service/AuthService";
import { LANGUAGES } from "../../i18n/translations";
import { assets } from "../../assets/assets";
import RecoveryCodeModal from "../../components/RecoveryCodeModal/RecoveryCodeModal";

const Login = () => {
  const { setAuthData, language, setLanguage, t } = useContext(AppContext);
  const navigate = useNavigate();
  const location = useLocation();
  const [loading, setLoading] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [showRecovery, setShowRecovery] = useState(false);
  const [showRecoveryPassword, setShowRecoveryPassword] = useState(false);
  const [recoveryLoading, setRecoveryLoading] = useState(false);
  const [nextRecoveryCode, setNextRecoveryCode] = useState("");
  const [recovery, setRecovery] = useState({ email: location.state?.email || "", recoveryCode: "", newPassword: "" });
  const [data, setData] = useState({
    email: location.state?.email || "",
    password: "",
  });

  const onChangeHandler = (e) => {
    const { name, value } = e.target;
    setData((prev) => ({ ...prev, [name]: value }));
  };

  const onSubmitHandler = async (e) => {
    e.preventDefault();
    setLoading(true);
    try {
      const response = await login({ ...data, email: data.email.trim() });
      if (response.status === 200) {
        toast.success(t("auth_login_success"));
        localStorage.setItem("token", response.data.token);
        localStorage.setItem("role", response.data.role);
        setAuthData(response.data.token, response.data.role);
        navigate("/dashboard");
      }
    } catch (error) {
      const status = error.response?.status;
      const serverMsg = error.response?.data?.message;
      if (status === 403 && serverMsg) {
        toast.error(serverMsg);
      } else if (!error.response) {
        toast.error("Could not reach the billing server. Check that the backend is running, then try again.");
      } else if (status === 401) {
        toast.error(t("auth_login_error"));
      } else {
        toast.error(serverMsg || "Sign-in failed. Please try again.");
      }
    } finally {
      setLoading(false);
    }
  };

  const onRecoverySubmit = async (event) => {
    event.preventDefault();
    setRecoveryLoading(true);
    const cleanEmail = recovery.email.trim().toLowerCase();
    try {
      const response = await resetAdminPasswordWithRecoveryCode({ ...recovery, email: cleanEmail });
      setData((current) => ({ ...current, email: cleanEmail, password: "" }));
      setRecovery({ email: cleanEmail, recoveryCode: "", newPassword: "" });
      setShowRecoveryPassword(false);
      const freshCode = response.data?.recoveryCode || "";
      if (freshCode) {
        setNextRecoveryCode(freshCode);
        toast.success("Admin password reset! Save your new backup recovery code.");
      } else {
        toast.success("Admin password reset. Sign in with your new password.");
        setShowRecovery(false);
      }
    } catch (error) {
      if (!error.response) {
        toast.error("Could not reach the billing server. Check that the backend is running, then try again.");
      } else {
        toast.error(error.response?.data?.message || "Could not reset the admin password");
      }
    } finally {
      setRecoveryLoading(false);
    }
  };

  return (
    <div className="login-background">
      <div className="auth-card">
        <div className="auth-card-accent" />
        <div className="auth-card-body">
          <div className="d-flex justify-content-end mb-2">
            <select
              className="form-select form-select-sm"
              style={{ width: "auto", fontSize: "0.8rem" }}
              value={language}
              onChange={(e) => setLanguage(e.target.value)}
              aria-label={t("language_aria")}
            >
              {LANGUAGES.map((lang) => (
                <option key={lang.code} value={lang.code}>
                  🌐 {lang.nativeLabel}
                </option>
              ))}
            </select>
          </div>

          <div className="text-center mb-3">
            <img
              src={assets.brandLogo}
              alt="HisabKitab — Smart Billing. Smarter Business."
              className="auth-logo mb-2"
            />
            <p className="text-muted small mb-0">
              {showRecovery ? t("auth_reset_subtitle") : t("auth_intro")}
            </p>
          </div>

          {showRecovery ? (
            <form onSubmit={onRecoverySubmit}>
              <div className="mb-2">
                <label className="form-label small fw-semibold text-secondary mb-1" htmlFor="recovery-email">
                  {t("auth_admin_email")}
                </label>
                <input
                  id="recovery-email"
                  type="email"
                  placeholder="owner@yourshop.com"
                  className="form-control"
                  required
                  autoComplete="username"
                  value={recovery.email}
                  onChange={(event) => setRecovery((value) => ({ ...value, email: event.target.value }))}
                />
              </div>

              <div className="mb-2">
                <label className="form-label small fw-semibold text-secondary mb-1" htmlFor="recovery-code">
                  {t("auth_recovery_code")}
                </label>
                <input
                  id="recovery-code"
                  placeholder="HK-XXXX-XXXX"
                  className="form-control font-monospace text-uppercase"
                  required
                  autoComplete="off"
                  value={recovery.recoveryCode}
                  onChange={(event) => setRecovery((value) => ({ ...value, recoveryCode: event.target.value.toUpperCase() }))}
                />
              </div>

              <div className="mb-3">
                <label className="form-label small fw-semibold text-secondary mb-1" htmlFor="recovery-new-password">
                  {t("auth_new_password")}
                </label>
                <input
                  id="recovery-new-password"
                  type={showRecoveryPassword ? "text" : "password"}
                  placeholder="••••••••"
                  className="form-control"
                  required
                  minLength={8}
                  maxLength={64}
                  autoComplete="new-password"
                  value={recovery.newPassword}
                  onChange={(event) => setRecovery((value) => ({ ...value, newPassword: event.target.value }))}
                />
                <div className="d-flex justify-content-between align-items-center mt-2">
                  <span className="small text-muted">{t("auth_password_chars")}</span>
                  <div className="form-check mb-0">
                    <input
                      className="form-check-input"
                      type="checkbox"
                      id="show-recovery-password"
                      checked={showRecoveryPassword}
                      onChange={(event) => setShowRecoveryPassword(event.target.checked)}
                    />
                    <label className="form-check-label small text-secondary" htmlFor="show-recovery-password">
                      {t("auth_show_password")}
                    </label>
                  </div>
                </div>
              </div>

              <div className="d-grid">
                <button type="submit" className="btn auth-submit-btn" disabled={recoveryLoading}>
                  {recoveryLoading ? t("auth_resetting_btn") : t("auth_reset_btn")}
                </button>
              </div>
            </form>
          ) : (
            <form onSubmit={onSubmitHandler}>
              <div className="mb-3">
                <label htmlFor="email" className="form-label small fw-semibold text-secondary mb-1">
                  {t("auth_email_or_id")}
                </label>
                <input
                  type="text"
                  name="email"
                  id="email"
                  placeholder={t("auth_email_or_id")}
                  className="form-control"
                  required
                  autoComplete="username"
                  autoCapitalize="none"
                  spellCheck={false}
                  onChange={onChangeHandler}
                  value={data.email}
                />
              </div>

              <div className="mb-3">
                <label htmlFor="password" className="form-label small fw-semibold text-secondary mb-1">
                  {t("login_password")}
                </label>
                <input
                  type={showPassword ? "text" : "password"}
                  name="password"
                  id="password"
                  placeholder="••••••••"
                  className="form-control"
                  required
                  autoComplete="current-password"
                  onChange={onChangeHandler}
                  value={data.password}
                />
                <div className="d-flex justify-content-between align-items-center mt-2">
                  <div className="form-check mb-0">
                    <input
                      className="form-check-input"
                      type="checkbox"
                      id="show-login-password"
                      checked={showPassword}
                      onChange={(event) => setShowPassword(event.target.checked)}
                    />
                    <label className="form-check-label small text-secondary" htmlFor="show-login-password">
                      {t("auth_show_password")}
                    </label>
                  </div>
                  <button
                    type="button"
                    className="btn btn-link btn-sm p-0 auth-link"
                    onClick={() => {
                      setRecovery((value) => ({ ...value, email: data.email.trim() }));
                      setShowRecovery(true);
                    }}
                  >
                    {t("auth_forgot_password")}
                  </button>
                </div>
              </div>

              <div className="d-grid">
                <button type="submit" className="btn auth-submit-btn" disabled={loading}>
                  {loading ? t("common_loading") : t("auth_signin")}
                </button>
              </div>
            </form>
          )}

          <div className="mt-3 pt-2 border-top text-center small text-secondary">
            {showRecovery ? (
              <button
                type="button"
                className="btn btn-link btn-sm p-0 auth-link"
                onClick={() => setShowRecovery(false)}
              >
                {t("auth_back_signin")}
              </button>
            ) : (
              <>
                {t("auth_new_here")}{" "}
                <Link to="/signup" className="auth-link">
                  {t("auth_create_account")}
                </Link>
              </>
            )}
          </div>
        </div>
      </div>
      <RecoveryCodeModal
        code={nextRecoveryCode}
        accountLabel={data.email}
        title="Password updated — save your next recovery code"
        subtitle="Your previous backup code was used and retired. Save this new single-use Store Recovery Code somewhere private, then sign in."
        confirmLabel="I saved it — sign in"
        titleId="next-recovery-code-title"
        onConfirm={() => {
          setNextRecoveryCode("");
          setShowRecovery(false);
        }}
      />
    </div>
  );
};

export default Login;
