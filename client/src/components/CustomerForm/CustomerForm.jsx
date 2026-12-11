import { useContext, useEffect, useRef } from "react";
import "./CustomerForm.css";
import { AppContext } from "../../context/AppContext";
import { lookupCustomerByPhone } from "../../service/CustomerService";
import { isValidIndianMobile, normalizeIndianMobileInput } from "../../util/indianPhone";
import { getStoreLoyaltyPolicy } from "../../util/loyaltyConfig";

const CustomerForm = ({
  customerName,
  mobileNumber,
  setCustomerName,
  setMobileNumber,
  loyaltyCustomer,
  setLoyaltyCustomer,
  redeemPoints,
  setRedeemPoints,
}) => {
  const { storeSettings, t } = useContext(AppContext);
  const { active: loyaltyEnabled, earnPercent, pointValue, minOrderAmount } = getStoreLoyaltyPolicy(storeSettings);
  const lookupSequence = useRef(0);
  const customerNameRef = useRef(customerName);
  const autoFilledNameRef = useRef("");

  useEffect(() => {
    customerNameRef.current = customerName;
  }, [customerName]);

  useEffect(() => {
    const sequence = ++lookupSequence.current;
    const clean = mobileNumber.trim();
    if (autoFilledNameRef.current && customerNameRef.current === autoFilledNameRef.current) {
      setCustomerName("");
      customerNameRef.current = "";
    }
    autoFilledNameRef.current = "";

    if (!isValidIndianMobile(clean)) {
      setLoyaltyCustomer(null);
      setRedeemPoints(0);
      return;
    }

    // Never carry one customer's balance or redemption into another phone lookup.
    setLoyaltyCustomer(null);
    setRedeemPoints(0);

    const timer = setTimeout(async () => {
      try {
        const res = await lookupCustomerByPhone(clean);
        if (sequence !== lookupSequence.current) return;
        if (res.status === 200 && res.data) {
          setLoyaltyCustomer(res.data);
          if (!customerNameRef.current && res.data.name) {
            setCustomerName(res.data.name);
            customerNameRef.current = res.data.name;
            autoFilledNameRef.current = res.data.name;
          }
        } else {
          setLoyaltyCustomer(null);
          setRedeemPoints(0);
        }
      } catch {
        if (sequence === lookupSequence.current) {
          setLoyaltyCustomer(null);
          setRedeemPoints(0);
        }
      }
    }, 300);

    return () => clearTimeout(timer);
  }, [mobileNumber]); // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <div className="p-2">
      <div className="mb-2">
        <div className="d-flex align-items-center gap-2">
          <label htmlFor="mobileNumber" className="col-4 small">
            {t("pos_mobile")}
          </label>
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
            onChange={(e) => setMobileNumber(normalizeIndianMobileInput(e.target.value))}
            value={mobileNumber}
            required
          />
        </div>
      </div>

      <div className="mb-2">
        <div className="d-flex align-items-center gap-2">
          <label htmlFor="customerName" className="col-4 small">
            {t("pos_customer")}
          </label>
          <input
            type="text"
            id="customerName"
            className="form-control form-control-sm"
            placeholder={t("pos_customer_name")}
            onChange={(e) => {
              autoFilledNameRef.current = "";
              setCustomerName(e.target.value);
            }}
            value={customerName}
            required
          />
        </div>
      </div>

      {loyaltyEnabled && loyaltyCustomer && (
        <div className="loyalty-points-card mt-2">
          <div>
            <span className="loyalty-balance d-block">
              <i className="bi bi-award me-1"></i>
              {loyaltyCustomer.loyaltyPoints} pts (worth ₹{Math.round(loyaltyCustomer.loyaltyPoints * pointValue)} • {loyaltyCustomer.visitCount} visits)
            </span>
            <span className="small text-secondary" style={{ fontSize: "0.7rem" }}>
              Earn {earnPercent}% (1 pt = ₹{pointValue}
              {minOrderAmount > 0 ? ` on ₹${minOrderAmount}+` : ""})
            </span>
          </div>
          {loyaltyCustomer.loyaltyPoints > 0 && (
            <label className="loyalty-redeem-control" htmlFor="loyalty-redeem-points">
              <span>{t("pos_redeem")}</span>
              <span className="loyalty-points-input">
              <input
                id="loyalty-redeem-points"
                type="number"
                min={0}
                max={loyaltyCustomer.loyaltyPoints}
                step={1}
                inputMode="numeric"
                placeholder="0"
                aria-label={t("pos_points_aria").replace("{count}", loyaltyCustomer.loyaltyPoints)}
                value={redeemPoints > 0 ? redeemPoints : ""}
                onChange={(e) => {
                  const parsed = Number.parseInt(e.target.value, 10);
                  const val = e.target.value === "" || Number.isNaN(parsed)
                    ? 0
                    : Math.max(0, Math.min(loyaltyCustomer.loyaltyPoints, parsed));
                  setRedeemPoints(val);
                }}
                className="loyalty-redeem-input"
              />
                <span>{t("pos_points")}</span>
              </span>
            </label>
          )}
        </div>
      )}
    </div>
  );
};

export default CustomerForm;
