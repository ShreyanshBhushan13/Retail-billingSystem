import { useCallback, useContext, useEffect, useRef, useState } from "react";
import "./Login.css";
import toast from "react-hot-toast";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { AppContext } from "../../context/AppContext";
import {
  googleLogin,
  login,
  requestAppPasswordReset,
  resetAppPasswordWithOtp,
} from "../../service/AuthService";
import { LANGUAGES } from "../../i18n/translations";
import { assets } from "../../assets/assets";
import { renderGoogleIdentityButton } from "../../util/googleIdentity";
import { OTP_RESEND_COOLDOWN_SECONDS, formatOtpCountdown, translateAuthScreen } from "../../i18n/authScreenTranslations";
import OtpRequestStatus from "../../components/OtpRequestStatus/OtpRequestStatus";
import { fetchPublicStoreSettings } from "../../service/SettingsService";

const normalizeAuthIdentifier = (value) => {
  const identifier = value.trim();
  return identifier.includes("@") ? identifier.toLowerCase() : identifier;
};

const authRequestErrorMessage = (error, fallback) => {
  const serverMessage = error.response?.data?.message || error.response?.data?.detail;
  if (serverMessage) return serverMessage;
  if (error.code === "ECONNABORTED" || error.code === "ETIMEDOUT") {
    return "Email delivery timed out. Please try again in a moment.";
  }
  if (!error.response) return "Unable to reach the server right now. Please check your connection and try again.";
  if (error.response.status === 401) return "Your session could not be verified. Please try signing in again.";
  return `${fallback}. Please try again.`;
};

const Login = () => {
  const { setAuthData, language, setLanguage, t } = useContext(AppContext);
  const tx = (key, values) => translateAuthScreen(language, key, values);
  const navigate = useNavigate();
  const location = useLocation();
  const [mode, setMode] = useState(() => location.pathname === "/forgot-password" ? "reset" : "login");
  const googleButtonRef = useRef(null);
  const otpRequestInFlight = useRef(false);
  const googleClientId = import.meta.env.VITE_GOOGLE_CLIENT_ID
    || "513011234475-nhmotofb0lbdevp89ietge86nectnr8d.apps.googleusercontent.com";
  const [loginData, setLoginData] = useState({ email: "", password: "", storeCode: "" });
  const [showStoreCode, setShowStoreCode] = useState(false);
  const [otpData, setOtpData] = useState(() => ({ email: location.state?.email || "", code: "", newPassword: "" }));
  const [otpSent, setOtpSent] = useState(false);
  const [resendCooldown, setResendCooldown] = useState(0);
  const [sendingOtp, setSendingOtp] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [showResetPassword, setShowResetPassword] = useState(false);
  const [busy, setBusy] = useState(false);
  const [serverWaking, setServerWaking] = useState(false);

  useEffect(() => {
    let active = true;
    const timer = window.setTimeout(() => {
      if (active) setServerWaking(true);
    }, 2500);
    fetchPublicStoreSettings()
      .catch(() => {})
      .finally(() => {
        window.clearTimeout(timer);
        if (active) setServerWaking(false);
      });
    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, []);

  useEffect(() => {
    setMode(location.pathname === "/forgot-password" ? "reset" : "login");
  }, [location.pathname]);

  useEffect(() => {
    if (resendCooldown <= 0) return undefined;
    const timer = window.setTimeout(() => {
      setResendCooldown((current) => Math.max(0, current - 1));
    }, 1000);
    return () => window.clearTimeout(timer);
  }, [otpSent, resendCooldown]);

  const saveLogin = useCallback((auth) => {
    localStorage.setItem("token", auth.token);
    localStorage.setItem("role", auth.role);
    setAuthData(auth.token, auth.role);
    navigate("/dashboard");
  }, [navigate, setAuthData]);

  useEffect(() => {
    if (mode !== "login" || !googleClientId || !googleButtonRef.current) return undefined;
    let attempts = 0;
    const renderButton = () => {
      if (googleButtonRef.current && renderGoogleIdentityButton(
        googleButtonRef.current,
        googleClientId,
        async ({ credential }) => {
            setBusy(true);
            try {
              const response = await googleLogin(credential);
              toast.success("Signed in with Google");
              saveLogin(response.data);
            } catch (error) {
              const status = error.response?.status;
              const message = error.response?.data?.message;
              if (message) toast.error(message);
              else if (!error.response) toast.error("Unable to reach the server right now. Please try again.");
              else if (status === 404) toast.error("No admin account found. Register the store first.");
              else if (status === 401) toast.error("Google sign-in could not be verified. Please try again.");
              else toast.error("Google sign-in failed. Please try again.");
            } finally {
              setBusy(false);
            }
          },
        {
          theme: "outline", size: "large", shape: "pill", text: "continue_with", width: 320, locale: language,
        },
      )) {
        return;
      }
      attempts += 1;
      if (attempts < 30) window.setTimeout(renderButton, 200);
    };
    renderButton();
    return () => { attempts = 30; };
  }, [googleClientId, language, mode, saveLogin]);

  const submitCashierLogin = async (event) => {
    event.preventDefault();
    setBusy(true);
    try {
      const response = await login({
        email: loginData.email.trim(),
        password: loginData.password,
        ...(loginData.storeCode.trim() ? { storeCode: loginData.storeCode.trim().toUpperCase() } : {}),
      });
      toast.success(t("auth_login_success"));
      saveLogin(response.data);
    } catch (error) {
      const message = error.response?.data?.message || error.response?.data?.detail;
      if (message && /store code/i.test(message)) {
        setShowStoreCode(true);
      }
      if (!error.response) toast.error("Could not reach the billing server. Try again when it is online.", { id: "login-error" });
      else if (error.response.status === 401) toast.error(t("auth_login_error"), { id: "login-error" });
      else toast.error(message || "Sign-in failed. Please try again.", { id: "login-error" });
    } finally {
      setBusy(false);
    }
  };

  const submitPasswordReset = async (event) => {
    event.preventDefault();
    if (otpSent) {
      setBusy(true);
    } else {
      if (otpRequestInFlight.current) return;
      otpRequestInFlight.current = true;
      setSendingOtp(true);
      setResendCooldown(OTP_RESEND_COOLDOWN_SECONDS);
    }
    const email = normalizeAuthIdentifier(otpData.email);
    try {
      if (!otpSent) {
        await requestAppPasswordReset(email);
        setOtpSent(true);
      } else {
        await resetAppPasswordWithOtp({ ...otpData, email });
        toast.success(tx("password_updated_notice"));
        setOtpSent(false);
        setResendCooldown(0);
        setOtpData({ email: "", code: "", newPassword: "" });
        navigate("/login", { replace: true });
      }
    } catch (error) {
      const message = error.response?.data?.message || "";
      if (/wait 30 seconds/i.test(message)) {
        setOtpSent(true);
        setResendCooldown(OTP_RESEND_COOLDOWN_SECONDS);
      } else if (!otpSent) {
        setResendCooldown(0);
      }
      const displayMessage = /no account found for this email or user id/i.test(message)
        ? tx("reset_account_not_found")
        : authRequestErrorMessage(error, tx("otp_send_failed"));
      toast.error(displayMessage, { id: "password-reset-otp" });
    } finally {
      setBusy(false);
      setSendingOtp(false);
      otpRequestInFlight.current = false;
    }
  };

  const resendPasswordResetOtp = async () => {
    if (otpRequestInFlight.current) return;
    otpRequestInFlight.current = true;
    setSendingOtp(true);
    setResendCooldown(OTP_RESEND_COOLDOWN_SECONDS);
    try {
      await requestAppPasswordReset(normalizeAuthIdentifier(otpData.email));
      setOtpData((current) => ({ ...current, code: "" }));
    } catch (error) {
      const message = error.response?.data?.message || "";
      if (!/wait 30 seconds/i.test(message)) setResendCooldown(0);
      const displayMessage = /no account found for this email or user id/i.test(message)
        ? tx("reset_account_not_found")
        : authRequestErrorMessage(error, tx("otp_send_failed"));
      toast.error(displayMessage, { id: "password-reset-otp" });
    } finally {
      setSendingOtp(false);
      otpRequestInFlight.current = false;
    }
  };

  return (
    <div className="login-background">
      <div className="auth-card">
        <div className="auth-card-accent" />
        <div className="auth-card-body">
          <div className="d-flex justify-content-between align-items-center mb-2 gap-2">
            {serverWaking ? (
              <span className="badge text-bg-warning text-dark d-inline-flex align-items-center gap-1" style={{ fontSize: "0.72rem" }}>
                <span className="spinner-border spinner-border-sm" style={{ width: "0.65rem", height: "0.65rem" }} aria-hidden="true" />
                Waking up server...
              </span>
            ) : <span />}
            <select className="form-select form-select-sm" style={{ width: "auto", fontSize: "0.8rem" }} value={language} onChange={(event) => setLanguage(event.target.value)} aria-label={t("language_aria")}>
              {LANGUAGES.map((item) => <option key={item.code} value={item.code}>{item.nativeLabel}</option>)}
            </select>
          </div>

          <div className="text-center mb-3">
            <img src={assets.brandLogo} alt="HisabKitab" className="auth-logo mb-2" />
            {mode === "reset"
              ? <p className="text-muted small mb-0">{t("auth_forgot_password")}</p>
              : <p className="text-muted small mb-0">{t("auth_intro")}</p>}
          </div>

          {mode === "login" && <div className="text-center small text-secondary mb-3">
            {t("auth_new_here")} <Link to="/signup" className="auth-link">{t("auth_create_account")}</Link>
          </div>}

          {mode === "reset" ? (
            <form onSubmit={submitPasswordReset}>
              <div className="mb-3">
                <label className="form-label small fw-semibold text-secondary mb-1" htmlFor="reset-email">{t("auth_email_or_id")}</label>
                <input id="reset-email" type="text" className="form-control" autoComplete="username" placeholder={tx("email_placeholder")} value={otpData.email} onChange={(event) => setOtpData((current) => ({ ...current, email: event.target.value }))} required disabled={busy || sendingOtp} />
              </div>
              {otpSent && <>
                <div className="mb-3">
                  <label className="form-label small fw-semibold" htmlFor="reset-otp">{tx("email_otp")}</label>
                  <input id="reset-otp" className="form-control" inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={otpData.code} onChange={(event) => setOtpData((current) => ({ ...current, code: event.target.value.replace(/\D/g, "").slice(0, 6) }))} required />
                </div>
                <div className="mb-3">
                  <label className="form-label small fw-semibold" htmlFor="reset-new-password">{tx("new_app_password")}</label>
                  <input id="reset-new-password" type={showResetPassword ? "text" : "password"} className="form-control" placeholder={tx("new_password_placeholder")} minLength={8} maxLength={64} autoComplete="new-password" value={otpData.newPassword} onChange={(event) => setOtpData((current) => ({ ...current, newPassword: event.target.value }))} required />
                  <div className="form-check mt-2">
                    <input className="form-check-input" type="checkbox" id="show-reset-password" checked={showResetPassword} onChange={(event) => setShowResetPassword(event.target.checked)} />
                    <label className="form-check-label small text-secondary" htmlFor="show-reset-password">{t("auth_show_password")}</label>
                  </div>
                </div>
              </>}
              <div className="d-grid"><button type="submit" className="btn auth-submit-btn" disabled={busy || sendingOtp} aria-busy={busy || sendingOtp}>
                {busy ? <><span className="spinner-border spinner-border-sm me-2" aria-hidden="true" />{tx("updating_app_password")}</> : otpSent ? tx("update_app_password") : tx("send_otp")}
              </button></div>
              <OtpRequestStatus cooldownSeconds={resendCooldown} cooldownText={tx("resend_countdown", { seconds: formatOtpCountdown(resendCooldown) })} />
              {otpSent && !sendingOtp && <div className="text-center" aria-live="polite">
                {resendCooldown > 0
                  ? null
                  : <button type="button" className="btn btn-link btn-sm auth-link" disabled={busy || sendingOtp} onClick={resendPasswordResetOtp}>{tx("resend_otp")}</button>}
              </div>}
              <div className="text-center mt-3"><button type="button" className="btn btn-link btn-sm auth-link" onClick={() => { setShowResetPassword(false); setMode("login"); navigate("/login"); }}>{t("auth_back_signin")}</button></div>
            </form>
          ) : <>
            <form onSubmit={submitCashierLogin}>
              <div className="mb-3">
                <label htmlFor="cashier-email" className="form-label small fw-semibold text-secondary mb-1">{t("auth_email_or_id")}</label>
                <input id="cashier-email" type="text" className="form-control" placeholder={tx("email_placeholder")} required autoComplete="username" autoCapitalize="none" spellCheck={false} value={loginData.email} onChange={(event) => setLoginData((current) => ({ ...current, email: event.target.value }))} />
              </div>
              <div className="mb-3">
                <label htmlFor="cashier-password" className="form-label small fw-semibold text-secondary mb-1">{t("login_password")}</label>
                <input id="cashier-password" type={showPassword ? "text" : "password"} className="form-control" placeholder={tx("password_placeholder")} required autoComplete="current-password" value={loginData.password} onChange={(event) => setLoginData((current) => ({ ...current, password: event.target.value }))} />
                <div className="d-flex justify-content-between align-items-center mt-2">
                  <div className="form-check mb-0"><input className="form-check-input" type="checkbox" id="show-cashier-password" checked={showPassword} onChange={(event) => setShowPassword(event.target.checked)} /><label className="form-check-label small text-secondary" htmlFor="show-cashier-password">{t("auth_show_password")}</label></div>
                  <Link
                    to="/forgot-password"
                    state={{ email: loginData.email.trim() }}
                    className="btn btn-link btn-sm p-0 auth-link"
                    onClick={() => {
                      setOtpData({ email: loginData.email.trim(), code: "", newPassword: "" });
                      setOtpSent(false);
                      setResendCooldown(0);
                      setShowResetPassword(false);
                      setMode("reset");
                    }}
                  >
                    {t("auth_forgot_password")}
                  </Link>
                </div>
              </div>
              {showStoreCode && (
                <div className="mb-3">
                  <label htmlFor="login-store-code" className="form-label small fw-semibold text-secondary mb-1">Store Code</label>
                  <input
                    id="login-store-code"
                    type="text"
                    className="form-control text-uppercase"
                    placeholder="e.g. STR-XXXXXX"
                    value={loginData.storeCode}
                    onChange={(event) => setLoginData((current) => ({ ...current, storeCode: event.target.value.toUpperCase() }))}
                  />
                </div>
              )}
              <div className="d-grid"><button type="submit" className="btn auth-submit-btn" disabled={busy}>{busy ? t("common_loading") : t("auth_signin")}</button></div>
            </form>
            <div className="auth-social-divider d-flex align-items-center gap-2 my-2"><hr className="flex-grow-1" /><span className="small text-muted">{tx("or")}</span><hr className="flex-grow-1" /></div>
            {googleClientId ? <div className="d-flex justify-content-center mb-1" ref={googleButtonRef} /> : (
              <div className="w-100 mb-2">
                <button type="button" className="btn btn-outline-secondary w-100" disabled>{tx("google_continue")}</button>
                <div className="small text-muted text-center mt-1">{tx("google_setup_needed")}</div>
              </div>
            )}
          </>}

        </div>
      </div>
    </div>
  );
};

export default Login;
