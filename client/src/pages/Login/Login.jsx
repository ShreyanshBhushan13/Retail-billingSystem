import { useContext, useState } from "react";
import "./Login.css";
import toast from "react-hot-toast";
import { useNavigate } from "react-router-dom";
import { AppContext } from "../../context/AppContext";
import { login } from "../../service/AuthService";
import { LANGUAGES } from "../../i18n/translations";

const Login = () => {
  const { setAuthData, storeSettings, language, setLanguage, t } = useContext(AppContext);
  const navigate = useNavigate();
  const [loading, setLoading] = useState(false);
  const [data, setData] = useState({
    email: "",
    password: "",
  });

  const onChangeHandler = (e) => {
    const name = e.target.name;
    const value = e.target.value;
    setData((prev) => ({ ...prev, [name]: value }));
  };

  const onSubmitHandler = async (e) => {
    e.preventDefault();
    setLoading(true);
    try {
      const response = await login(data);
      if (response.status === 200) {
        toast.success("Login successful");
        localStorage.setItem("token", response.data.token);
        localStorage.setItem("role", response.data.role);
        setAuthData(response.data.token, response.data.role);
        navigate("/dashboard");
      }
    } catch (error) {
      console.error(error);
      toast.error("Email/Password Invalid");
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="bg-light d-flex align-items-center justify-content-center vh-100 login-background">
      <div className="card shadow-lg w-100" style={{ maxWidth: "480px" }}>
        <div className="card-body">
          <div className="d-flex justify-content-end mb-2">
            <select
              className="form-select form-select-sm"
              style={{ width: "auto" }}
              value={language}
              onChange={(e) => setLanguage(e.target.value)}
            >
              {LANGUAGES.map((lang) => (
                <option key={lang.code} value={lang.code}>
                  🌐 {lang.nativeLabel}
                </option>
              ))}
            </select>
          </div>

          <div className="text-center">
            {storeSettings?.logoUrl && (
              <img
                src={storeSettings.logoUrl}
                alt={storeSettings.shopName}
                height={52}
                className="mb-2 rounded"
              />
            )}
            <h1 className="card-title">{storeSettings?.shopName || t("login_signin")}</h1>
            <p className="card-text text-muted">
              {storeSettings?.tagline || "Sign in below to access your account"}
            </p>
          </div>

          <div className="mt-4">
            <form onSubmit={onSubmitHandler}>
              <div className="mb-4">
                <label htmlFor="email" className="form-label text-muted">
                  {t("login_email")}
                </label>
                <input
                  type="text"
                  name="email"
                  id="email"
                  placeholder="yourname@example.com"
                  className="form-control"
                  onChange={onChangeHandler}
                  value={data.email}
                />
              </div>

              <div className="mb-4">
                <label htmlFor="password" className="form-label text-muted">
                  {t("login_password")}
                </label>
                <input
                  type="password"
                  name="password"
                  id="password"
                  placeholder="**********"
                  className="form-control"
                  onChange={onChangeHandler}
                  value={data.password}
                />
              </div>
              <div className="d-grid">
                <button type="submit" className="btn btn-dark btn-lg" disabled={loading}>
                  {loading ? "loading..." : t("login_signin")}
                </button>
              </div>
            </form>

            <div className="mt-3 pt-3 border-top text-center">
              <div className="small text-muted mb-2">Demo Accounts (Dev Mode)</div>
              <div className="d-flex justify-content-center gap-2">
                <button
                  type="button"
                  className="btn btn-outline-secondary btn-sm"
                  onClick={() => setData({ email: "admin@store.com", password: "admin123" })}
                >
                  Fill Admin
                </button>
                <button
                  type="button"
                  className="btn btn-outline-secondary btn-sm"
                  onClick={() => setData({ email: "cashier@store.com", password: "cashier123" })}
                >
                  Fill Cashier
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

export default Login;
