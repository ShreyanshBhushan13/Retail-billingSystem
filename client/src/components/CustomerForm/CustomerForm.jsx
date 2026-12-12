import { useContext, useState } from "react";
import "./CustomerForm.css";
import { AppContext } from "../../context/AppContext";
import { lookupCustomerByPhone } from "../../service/CustomerService";
import { isValidIndianMobile, normalizeIndianMobileInput } from "../../util/indianPhone";
import { getStoreLoyaltyPolicy } from "../../util/loyaltyConfig";
import toast from "react-hot-toast";

const CustomerForm = ({
  customerName,
  mobileNumber,
  customerEmail,
  setCustomerName,
  setMobileNumber,
  setCustomerEmail,
  loyaltyCustomer,
  setLoyaltyCustomer,
  redeemPoints,
  setRedeemPoints,
}) => {
  const { storeSettings, t } = useContext(AppContext);
  const { active: loyaltyEnabled, earnPercent, pointValue } = getStoreLoyaltyPolicy(storeSettings);
  const [lookingUp, setLookingUp] = useState(false);
  const [loyaltyOpen, setLoyaltyOpen] = useState(false);
  const redeemRupees = Math.round((Number(redeemPoints) || 0) * pointValue * 100) / 100;

  const updateMobileNumber = (value) => {
    const next = normalizeIndianMobileInput(value);
    setMobileNumber(next);
    if (loyaltyCustomer && next !== loyaltyCustomer.phoneNumber) {
      setLoyaltyCustomer(null);
      setRedeemPoints(0);
    }
  };

  const handleLookupCustomer = async () => {
    if (!isValidIndianMobile(mobileNumber)) {
      toast.error("Enter a valid 10-digit mobile number to check loyalty points");
      document.getElementById(loyaltyOpen ? "loyalty-mobile-number" : "mobileNumber")?.focus();
      return;
    }
    setLookingUp(true);
    try {
      const response = await lookupCustomerByPhone(mobileNumber.trim());
      if (response.data) {
        setLoyaltyCustomer(response.data);
        if (!customerName.trim() && response.data.name) setCustomerName(response.data.name);
        toast.success(`${response.data.loyaltyPoints || 0} loyalty points available`);
      } else {
        setLoyaltyCustomer(null);
        setRedeemPoints(0);
        toast("No loyalty record found for this mobile number");
      }
    } catch {
      setLoyaltyCustomer(null);
      setRedeemPoints(0);
      toast("No loyalty record found for this mobile number");
    } finally {
      setLookingUp(false);
    }
  };

  return (
    <>
      <div className="customer-checkout-form">
        <div className="customer-contact-row">
          <div className="customer-form-row">
            <label htmlFor="mobileNumber">{t("pos_mobile")}</label>
            <div className="customer-mobile-field">
              <input
                type="tel"
                id="mobileNumber"
                inputMode="numeric"
                pattern="[6-9][0-9]{9}"
                minLength={10}
                maxLength={10}
                title={t("pos_phone_title")}
                className="form-control form-control-sm"
                placeholder={t("pos_phone_hint")}
                onChange={(event) => updateMobileNumber(event.target.value)}
                value={mobileNumber}
                required
              />
              {loyaltyEnabled && (
                <button
                  type="button"
                  className={`customer-loyalty-trigger${loyaltyCustomer ? " has-points" : ""}`}
                  onClick={() => setLoyaltyOpen(true)}
                  title={t("pos_loyalty_check")}
                  aria-label={t("pos_loyalty_check")}
                >
                  <i className="bi bi-award-fill" aria-hidden="true" />
                </button>
              )}
            </div>
          </div>

          <div className="customer-form-row">
            <label htmlFor="customerEmail">{t("pos_email")}</label>
            <div className="input-group input-group-sm customer-email-field">
              <input
                type="text"
                id="customerEmail"
                inputMode="email"
                autoComplete="email"
                autoCapitalize="none"
                autoCorrect="off"
                className="form-control"
                placeholder={t("pos_email_hint")}
                value={customerEmail}
                onChange={(event) => setCustomerEmail(event.target.value.replace(/@gmail\.com$/i, ""))}
                maxLength={64}
                required
                aria-describedby="customer-email-domain"
              />
              <span className="input-group-text" id="customer-email-domain">@gmail.com</span>
            </div>
          </div>
        </div>

        <div className="customer-form-row customer-name-row">
          <label htmlFor="customerName">{t("pos_customer")}</label>
          <input
            type="text"
            id="customerName"
            className="form-control form-control-sm"
            placeholder={t("pos_customer_name")}
            onChange={(event) => setCustomerName(event.target.value)}
            value={customerName}
            required
          />
        </div>
      </div>

      {loyaltyEnabled && loyaltyOpen && (
        <div className="loyalty-modal-overlay" role="presentation" onMouseDown={(event) => {
          if (event.target === event.currentTarget) setLoyaltyOpen(false);
        }}>
          <section
            className="loyalty-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="loyalty-modal-title"
            onKeyDown={(event) => {
              if (event.key === "Escape") setLoyaltyOpen(false);
            }}
          >
            <header className="loyalty-modal-header">
              <span className="loyalty-modal-icon"><i className="bi bi-award-fill" aria-hidden="true" /></span>
              <div>
                <h2 id="loyalty-modal-title">{t("pos_loyalty_check")}</h2>
                <p>{t("pos_loyalty_available")}</p>
              </div>
              <button type="button" className="loyalty-modal-close" onClick={() => setLoyaltyOpen(false)} aria-label="Close loyalty points">
                <i className="bi bi-x-lg" aria-hidden="true" />
              </button>
            </header>

            <div className="loyalty-modal-body">
              <label htmlFor="loyalty-mobile-number">{t("pos_mobile")}</label>
              <div className="input-group">
                <input
                  id="loyalty-mobile-number"
                  type="tel"
                  inputMode="numeric"
                  pattern="[6-9][0-9]{9}"
                  maxLength={10}
                  className="form-control"
                  placeholder={t("pos_phone_hint")}
                  autoFocus
                  value={mobileNumber}
                  onChange={(event) => updateMobileNumber(event.target.value)}
                />
                <button type="button" className="btn btn-warning" onClick={handleLookupCustomer} disabled={lookingUp}>
                  {lookingUp ? <span className="spinner-border spinner-border-sm" aria-hidden="true" /> : t("pos_loyalty_check")}
                </button>
              </div>

              {loyaltyCustomer && (
                <section className="checkout-loyalty-card" aria-label={t("pos_loyalty_available")}>
                  <div className="checkout-loyalty-summary">
                    <span className="checkout-loyalty-icon"><i className="bi bi-award-fill" aria-hidden="true" /></span>
                    <div className="checkout-loyalty-copy">
                      <strong>{loyaltyCustomer.loyaltyPoints || 0} {t("pos_points")}</strong>
                      <small>{t("pos_loyalty_available")} · worth ₹{Math.round((loyaltyCustomer.loyaltyPoints || 0) * pointValue)}</small>
                    </div>
                    {redeemRupees > 0 && <span className="checkout-loyalty-discount">−₹{redeemRupees.toFixed(0)}</span>}
                  </div>
                  {loyaltyCustomer.loyaltyPoints > 0 && (
                    <div className="checkout-loyalty-redeem">
                      <label htmlFor="loyalty-redeem-points">{t("pos_redeem")}</label>
                      <input
                        id="loyalty-redeem-points"
                        type="number"
                        min="0"
                        max={loyaltyCustomer.loyaltyPoints}
                        step="1"
                        inputMode="numeric"
                        placeholder="0"
                        aria-label={t("pos_points_aria").replace("{count}", loyaltyCustomer.loyaltyPoints)}
                        value={redeemPoints > 0 ? redeemPoints : ""}
                        onChange={(event) => {
                          const parsed = Number.parseInt(event.target.value, 10);
                          const next = event.target.value === "" || Number.isNaN(parsed) ? 0 : parsed;
                          setRedeemPoints(Math.max(0, Math.min(loyaltyCustomer.loyaltyPoints, next)));
                        }}
                      />
                      <span>{t("pos_points")}</span>
                      <button type="button" onClick={() => setRedeemPoints(redeemPoints > 0 ? 0 : loyaltyCustomer.loyaltyPoints)}>
                        {redeemPoints > 0 ? t("pos_loyalty_clear") : t("pos_loyalty_use_max")}
                      </button>
                    </div>
                  )}
                  <small className="checkout-loyalty-earn">Earn {earnPercent}% · 1 point = ₹{pointValue}</small>
                </section>
              )}
            </div>

            <footer className="loyalty-modal-footer">
              <button type="button" className="btn btn-outline-secondary" onClick={() => setLoyaltyOpen(false)}>Close</button>
            </footer>
          </section>
        </div>
      )}
    </>
  );
};

export default CustomerForm;
