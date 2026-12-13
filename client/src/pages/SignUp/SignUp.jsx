import { useCallback, useContext, useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import toast from "react-hot-toast";
import { AppContext } from "../../context/AppContext";
import {
  registerStoreWithEmail,
  registerStoreWithGoogle,
  requestStoreSignupOtp,
} from "../../service/AuthService";
import { LANGUAGES } from "../../i18n/translations";
import { assets } from "../../assets/assets";
import "../Login/Login.css";
import { renderGoogleIdentityButton } from "../../util/googleIdentity";
import { OTP_RESEND_COOLDOWN_SECONDS, formatOtpCountdown, translateAuthScreen } from "../../i18n/authScreenTranslations";
import OtpRequestStatus from "../../components/OtpRequestStatus/OtpRequestStatus";

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const SignUp = () => {
  const navigate = useNavigate();
  const { setAuthData, language, setLanguage, t } = useContext(AppContext);
  const tx = (key, values) => translateAuthScreen(language, key, values);
  const [busy, setBusy] = useState(false);
  const [sendingOtp, setSendingOtp] = useState(false);
  const [otpSent, setOtpSent] = useState(false);
  const [resendCooldown, setResendCooldown] = useState(0);
  const [showValidation, setShowValidation] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [form, setForm] = useState({ name: "", email: "", password: "", verificationCode: "" });
  const nameValid = form.name.trim().length >= 2;
  const emailValid = EMAIL_PATTERN.test(form.email.trim());
  const codeValid = otpSent && form.verificationCode.length === 6;
  const passwordValid = form.password.length >= 8 && form.password.length <= 64
    && /\p{Lu}/u.test(form.password)
    && /\p{Ll}/u.test(form.password)
    && /\p{N}/u.test(form.password)
    && /[^\p{L}\p{N}\s]/u.test(form.password);
  const googleButtonRef = useRef(null);
  const googleClientId = import.meta.env.VITE_GOOGLE_CLIENT_ID
    || "513011234475-nhmotofb0lbdevp89ietge86nectnr8d.apps.googleusercontent.com";

  useEffect(() => {
    if (resendCooldown <= 0) return undefined;
    const timer = window.setTimeout(() => {
      setResendCooldown((current) => Math.max(0, current - 1));
    }, 1000);
    return () => window.clearTimeout(timer);
  }, [otpSent, resendCooldown]);

  const finishRegistration = useCallback((auth) => {
    localStorage.setItem("token", auth.token);
    localStorage.setItem("role", auth.role);
    setAuthData(auth.token, auth.role);
    navigate("/settings");
    toast.success(translateAuthScreen(language, "store_created_notice"));
  }, [language, navigate, setAuthData]);

  useEffect(() => {
    if (!googleClientId || !googleButtonRef.current) return undefined;
    let attempts = 0;
    const renderGoogleButton = () => {
      if (googleButtonRef.current && renderGoogleIdentityButton(
        googleButtonRef.current,
        googleClientId,
        async ({ credential }) => {
            setBusy(true);
            try {
              const response = await registerStoreWithGoogle(credential);
              finishRegistration(response.data.auth);
            } catch (error) {
              const status = error.response?.status;
              const message = error.response?.data?.message;
              if (message) toast.error(message);
              else if (!error.response) toast.error("Could not reach the billing server. Check that it is running.");
              else toast.error(`Could not create the store account (${status}). Check the billing server response.`);
            } finally {
              setBusy(false);
            }
          },
        {
          theme: "outline", size: "large", shape: "pill", text: "signup_with", width: 320, locale: language,
        },
      )) {
        return;
      }
      attempts += 1;
      if (attempts < 30) window.setTimeout(renderGoogleButton, 200);
    };
    renderGoogleButton();
    return () => { attempts = 30; };
  }, [finishRegistration, googleClientId, language]);

  const handleSendOtp = async () => {
    if (sendingOtp || busy || (otpSent && resendCooldown > 0)) return;
    const email = form.email.trim().toLowerCase();
    if (!EMAIL_PATTERN.test(email)) {
      toast.error(tx("email_format_hint"));
      return;
    }
    setSendingOtp(true);
    setResendCooldown(OTP_RESEND_COOLDOWN_SECONDS);
    try {
      const response = await requestStoreSignupOtp(email);
      setOtpSent(true);
      setForm((current) => ({ ...current, email, verificationCode: "" }));
      if (response.data?.message) toast.success(response.data.message);
    } catch (error) {
      const message = error.response?.data?.message || "";
      if (/wait 30 seconds/i.test(message)) setOtpSent(true);
      else setResendCooldown(0);
      toast.error(message || tx("otp_send_failed"));
    } finally {
      setSendingOtp(false);
    }
  };

  const handleEmailSignup = async (event) => {
    event.preventDefault();
    setShowValidation(true);
    if (!nameValid || !emailValid || !codeValid || !passwordValid) return;
    setBusy(true);
    try {
      const response = await registerStoreWithEmail({
        ...form,
        name: form.name.trim(),
        email: form.email.trim().toLowerCase(),
        createNewStore: true,
      });
      finishRegistration(response.data.auth);
    } catch (error) {
      toast.error(error.response?.data?.message || t("auth_signup_error"));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="login-background signup-page">
      <div className="auth-card">
        <div className="auth-card-accent" />
        <div className="auth-card-body">
          <div className="d-flex justify-content-end mb-2">
            <select className="form-select form-select-sm" style={{ width: "auto", fontSize: "0.8rem" }} value={language} onChange={(event) => setLanguage(event.target.value)} aria-label={t("language_aria")}>
              {LANGUAGES.map((item) => <option key={item.code} value={item.code}>{item.nativeLabel}</option>)}
            </select>
          </div>
          <div className="signup-header text-center mb-3">
            <img src={assets.brandLogo} alt="HisabKitab" className="auth-logo mb-2" />
            <h1 className="h5 fw-bold text-dark mb-1">{tx("register_title")}</h1>
            <p className="text-muted small mb-0">{tx("register_subtitle")}</p>
          </div>
          <form onSubmit={handleEmailSignup} noValidate>
            <div className="mb-2">
              <label htmlFor="signup-name" className="form-label small fw-semibold text-secondary mb-1">{t("auth_name")}</label>
              <input id="signup-name" className={`form-control${showValidation && !nameValid ? " is-invalid" : ""}`} placeholder={tx("name_placeholder")} autoComplete="name" minLength={2} maxLength={100} required value={form.name} aria-invalid={showValidation && !nameValid} onChange={(event) => setForm((current) => ({ ...current, name: event.target.value }))} />
              {showValidation && !nameValid && <div className="invalid-feedback">{tx("name_validation")}</div>}
            </div>
            <div className="mb-2">
              <label htmlFor="signup-email" className="form-label small fw-semibold text-secondary mb-1">{tx("email_id")}</label>
              <input id="signup-email" type="email" className={`form-control${showValidation && !emailValid ? " is-invalid" : ""}`} autoComplete="email" autoCapitalize="none" spellCheck={false} placeholder={tx("register_email_placeholder")} required pattern={EMAIL_PATTERN.source} title={tx("email_format_hint")} value={form.email} aria-invalid={showValidation && !emailValid} onChange={(event) => { setForm((current) => ({ ...current, email: event.target.value, verificationCode: "" })); setOtpSent(false); setResendCooldown(0); }} />
              {showValidation && !emailValid && <div className="invalid-feedback">{tx("email_format_hint")}</div>}
              <button type="button" className="btn btn-link btn-sm auth-link px-0" disabled={sendingOtp || busy || resendCooldown > 0} onClick={handleSendOtp}>{otpSent ? tx("resend_otp") : tx("send_email_code")}</button>
              <OtpRequestStatus cooldownSeconds={resendCooldown} cooldownText={tx("resend_countdown", { seconds: formatOtpCountdown(resendCooldown) })} className="justify-content-start" />
              {showValidation && emailValid && !otpSent && <div className="small text-danger" role="alert">{tx("verify_email_first")}</div>}
            </div>
            {otpSent && <div className="mb-2">
              <label htmlFor="signup-otp" className="form-label small fw-semibold text-secondary mb-1">{tx("email_otp")}</label>
              <input id="signup-otp" className={`form-control${showValidation && !codeValid ? " is-invalid" : ""}`} inputMode="numeric" autoComplete="one-time-code" minLength={6} maxLength={6} placeholder={tx("signup_otp_placeholder")} required value={form.verificationCode} aria-invalid={showValidation && !codeValid} onChange={(event) => setForm((current) => ({ ...current, verificationCode: event.target.value.replace(/\D/g, "").slice(0, 6) }))} />
              {showValidation && !codeValid && <div className="invalid-feedback">{tx("verify_email_first")}</div>}
            </div>}
            <div className="mb-3">
              <label htmlFor="signup-password" className="form-label small fw-semibold text-secondary mb-1">{t("login_password")}</label>
              <input id="signup-password" type={showPassword ? "text" : "password"} className={`form-control${showValidation && !passwordValid ? " is-invalid" : ""}`} placeholder={tx("password_placeholder")} autoComplete="new-password" minLength={8} maxLength={64} required value={form.password} aria-invalid={showValidation && !passwordValid} aria-describedby={showValidation && !passwordValid ? "signup-password-error" : undefined} onChange={(event) => setForm((current) => ({ ...current, password: event.target.value }))} />
              <div className="form-check mb-0 mt-1"><input className="form-check-input" type="checkbox" id="show-signup-password" checked={showPassword} onChange={(event) => setShowPassword(event.target.checked)} /><label className="form-check-label small text-secondary" htmlFor="show-signup-password">{t("auth_show_password")}</label></div>
              {showValidation && !passwordValid && <div id="signup-password-error" className="small text-danger" role="alert">{tx("password_rules")}</div>}
            </div>
            <div className="d-grid"><button type="submit" className="btn auth-submit-btn" disabled={busy || sendingOtp || !otpSent || form.verificationCode.length !== 6}>{busy ? <><span className="spinner-border spinner-border-sm me-2" aria-hidden="true" />{tx("creating_account")}</> : tx("create_store")}</button></div>
          </form>
          <div className="signup-social-divider d-flex align-items-center gap-2 my-2"><hr className="flex-grow-1" /><span className="small text-muted">{tx("or")}</span><hr className="flex-grow-1" /></div>
          {googleClientId ? <div className="d-flex justify-content-center" ref={googleButtonRef} /> : <>
            <button type="button" className="btn btn-outline-secondary w-100" disabled>{tx("google_signup")}</button>
            <div className="small text-muted text-center mt-2">{tx("google_signup_setup_needed")}</div>
          </>}
            <div className="signup-footer mt-2 pt-2 border-top text-center small text-secondary">
            {tx("already_admin")} <Link to="/login" className="auth-link">{t("auth_signin")}</Link>
          </div>
        </div>
      </div>
    </div>
  );
};

export default SignUp;
