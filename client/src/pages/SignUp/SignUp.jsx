import { useContext, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import { login, registerStore } from "../../service/AuthService";
import { LANGUAGES } from "../../i18n/translations";
import { assets } from "../../assets/assets";
import RecoveryCodeModal from "../../components/RecoveryCodeModal/RecoveryCodeModal";
import "../Login/Login.css";

const SignUp = () => {
  const navigate = useNavigate();
  const { setAuthData, language, setLanguage, t } = useContext(AppContext);
  const [loading, setLoading] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [recoveryCode, setRecoveryCode] = useState("");
  const [recoveryNext, setRecoveryNext] = useState("/login");
  const [recoveryEmail, setRecoveryEmail] = useState("");
  const [data, setData] = useState({ name: "", email: "", password: "" });

  const updateField = (event) => {
    setData((current) => ({ ...current, [event.target.name]: event.target.value }));
  };

  const submit = async (event) => {
    event.preventDefault();
    setLoading(true);
    const cleanEmail = data.email.trim().toLowerCase();
    try {
      const response = await registerStore({
        name: data.name.trim(),
        email: cleanEmail,
        password: data.password,
        createNewStore: true,
        shopType: "GENERAL",
        seedStarterCategories: true,
      });

      if (response.data.accessApproved) {
        setRecoveryEmail(cleanEmail);
        setRecoveryCode(response.data.recoveryCode || "");
        try {
          const loginResponse = await login({ email: cleanEmail, password: data.password });
          localStorage.setItem("token", loginResponse.data.token);
          localStorage.setItem("role", loginResponse.data.role);
          setAuthData(loginResponse.data.token, loginResponse.data.role);
          setRecoveryNext("/settings");
          toast.success("Store created! Set up your shop name, type, logo, and receipt details below.");
          if (!response.data.recoveryCode) navigate("/settings");
        } catch {
          setRecoveryNext("/login");
          toast.error("Your store was created, but automatic sign-in failed. Save the recovery code, then sign in.");
          if (!response.data.recoveryCode) navigate("/login", { state: { email: cleanEmail } });
        }
      } else {
        toast.success(t("auth_signup_waiting"));
        navigate("/login", { state: { email: cleanEmail } });
      }
    } catch (error) {
      toast.error(error.response?.data?.message || t("auth_signup_error"));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="login-background signup-page">
      <div className="auth-card">
        <div className="auth-card-accent" />
        <div className="auth-card-body">
          <div className="d-flex justify-content-end mb-2">
            <select
              className="form-select form-select-sm"
              style={{ width: "auto", fontSize: "0.8rem" }}
              value={language}
              onChange={(event) => setLanguage(event.target.value)}
              aria-label={t("language_aria")}
            >
              {LANGUAGES.map((item) => (
                <option key={item.code} value={item.code}>
                  🌐 {item.nativeLabel}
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
            <h1 className="h5 fw-bold text-dark mb-1">{t("auth_signup_title")}</h1>
            <p className="text-muted small mb-0">
              Create your store admin account
            </p>
          </div>

          <form onSubmit={submit}>
            <div className="mb-2">
              <label htmlFor="signup-name" className="form-label small fw-semibold text-secondary mb-1">
                {t("auth_name")}
              </label>
              <input
                id="signup-name"
                name="name"
                placeholder="Your full name"
                className="form-control"
                value={data.name}
                onChange={updateField}
                required
                minLength={2}
                maxLength={100}
                autoComplete="name"
              />
            </div>

            <div className="mb-2">
              <label htmlFor="signup-email" className="form-label small fw-semibold text-secondary mb-1">
                {t("auth_email")}
              </label>
              <input
                id="signup-email"
                name="email"
                type="email"
                placeholder="owner@yourshop.com"
                className="form-control"
                value={data.email}
                onChange={updateField}
                required
                maxLength={190}
                autoComplete="email"
                autoCapitalize="none"
                spellCheck="false"
              />
            </div>

            <div className="mb-3">
              <label htmlFor="signup-password" className="form-label small fw-semibold text-secondary mb-1">
                {t("login_password")}
              </label>
              <input
                id="signup-password"
                name="password"
                type={showPassword ? "text" : "password"}
                placeholder="••••••••"
                className="form-control"
                value={data.password}
                onChange={updateField}
                required
                minLength={8}
                maxLength={64}
                autoComplete="new-password"
              />
              <div className="d-flex justify-content-between align-items-center mt-2">
                <span className="small text-muted">{t("auth_password_length")}</span>
                <div className="form-check mb-0">
                  <input
                    className="form-check-input"
                    type="checkbox"
                    id="show-signup-password"
                    checked={showPassword}
                    onChange={(event) => setShowPassword(event.target.checked)}
                  />
                  <label className="form-check-label small text-secondary" htmlFor="show-signup-password">
                    {t("auth_show_password")}
                  </label>
                </div>
              </div>
            </div>

            <div className="d-grid">
              <button type="submit" className="btn auth-submit-btn" disabled={loading}>
                {loading ? t("common_creating") : t("auth_signup")}
              </button>
            </div>
          </form>

          <div className="mt-3 pt-2 border-top text-center small text-secondary">
            {t("auth_already")}{" "}
            <Link to="/login" className="auth-link">
              {t("auth_signin")}
            </Link>
          </div>
        </div>
      </div>
      <RecoveryCodeModal
        code={recoveryCode}
        accountLabel={recoveryEmail}
        confirmLabel="I saved it — continue"
        titleId="recovery-code-title"
        onConfirm={() => {
          setRecoveryCode("");
          navigate(recoveryNext, recoveryNext === "/login" ? { state: { email: recoveryEmail } } : undefined);
        }}
      />
    </div>
  );
};

export default SignUp;
