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
  setCustomerName,
  setMobileNumber,
  loyaltyCustomer,
  setLoyaltyCustomer,
  redeemPoints,
  setRedeemPoints,
}) => {
  const { storeSettings, t } = useContext(AppContext);
  const { active: loyaltyEnabled, earnPercent, pointValue, minOrderAmount } = getStoreLoyaltyPolicy(storeSettings);
  const [lookingUp, setLookingUp] = useState(false);

  const handleLookupCustomer = async () => {
    const clean = mobileNumber.trim();
    if (!isValidIndianMobile(clean)) {
      toast.error("Enter a valid 10-digit mobile number first");
      return;
    }
    setLookingUp(true);
    try {
      const res = await lookupCustomerByPhone(clean);
      if (res.status === 200 && res.data) {
        setLoyaltyCustomer(res.data);
        if (!customerName.trim() && res.data.name) {
          setCustomerName(res.data.name);
        }
        toast.success(`${res.data.name || "Customer"}: ${res.data.loyaltyPoints || 0} pts available`);
      } else {
        setLoyaltyCustomer(null);
        setRedeemPoints(0);
        toast("New customer — no loyalty points yet");
      }
    } catch {
      setLoyaltyCustomer(null);
      setRedeemPoints(0);
      toast("No existing loyalty record found for this number");
    } finally {
      setLookingUp(false);
    }
  };

  const redeemRupees = Math.round((Number(redeemPoints) || 0) * pointValue * 100) / 100;

  return (
    <div className="p-2">
      <div className="mb-2">
        <div className="d-flex align-items-center gap-2">
          <label htmlFor="mobileNumber" className="col-4 small">
            {t("pos_mobile")}
          </label>
          <div className="input-group input-group-sm">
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
              onChange={(e) => {
                const next = normalizeIndianMobileInput(e.target.value);
                setMobileNumber(next);
                if (loyaltyCustomer && next !== loyaltyCustomer.phoneNumber) {
                  setLoyaltyCustomer(null);
                  setRedeemPoints(0);
                }
              }}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  handleLookupCustomer();
                }
              }}
              value={mobileNumber}
              required
            />
            {loyaltyEnabled && (
              <button
                type="button"
                className="btn btn-outline-warning btn-sm"
                onClick={handleLookupCustomer}
                disabled={lookingUp}
                title="Check customer loyalty points"
              >
                {lookingUp ? (
                  <span className="spinner-border spinner-border-sm" />
                ) : (
                  <i className="bi bi-award"></i>
                )}
              </button>
            )}
          </div>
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
            onChange={(e) => setCustomerName(e.target.value)}
            value={customerName}
            required
          />
        </div>
      </div>

      {loyaltyEnabled && loyaltyCustomer && (
        <div className="loyalty-points-card mt-2">
          <div className="d-flex justify-content-between align-items-start w-100 gap-2">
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
            {redeemRupees > 0 && (
              <span className="badge bg-success bg-opacity-75 text-white">
                −₹{redeemRupees.toFixed(0)} off
              </span>
            )}
          </div>
          {loyaltyCustomer.loyaltyPoints > 0 && (
            <div className="d-flex align-items-center justify-content-between w-100 gap-2 pt-1 border-top border-secondary border-opacity-50">
              <label className="loyalty-redeem-control flex-grow-1" htmlFor="loyalty-redeem-points">
                <span>{t("pos_redeem")}</span>
                <span className="loyalty-points-input flex-grow-1 justify-content-end">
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
              <button
                type="button"
                className="btn btn-outline-warning btn-sm py-0 px-2"
                style={{ fontSize: "0.72rem", height: "34px" }}
                onClick={() => setRedeemPoints(redeemPoints > 0 ? 0 : loyaltyCustomer.loyaltyPoints)}
              >
                {redeemPoints > 0 ? "Clear" : "Use Max"}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default CustomerForm;
