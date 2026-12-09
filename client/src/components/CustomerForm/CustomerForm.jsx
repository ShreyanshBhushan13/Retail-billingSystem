import { useEffect } from "react";
import "./CustomerForm.css";
import { lookupCustomerByPhone } from "../../service/CustomerService";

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
  useEffect(() => {
    const clean = mobileNumber.trim();
    if (clean.length < 10) {
      setLoyaltyCustomer(null);
      setRedeemPoints(0);
      return;
    }

    const timer = setTimeout(async () => {
      try {
        const res = await lookupCustomerByPhone(clean);
        if (res.status === 200 && res.data) {
          setLoyaltyCustomer(res.data);
          if (!customerName && res.data.name) {
            setCustomerName(res.data.name);
          }
        } else {
          setLoyaltyCustomer(null);
          setRedeemPoints(0);
        }
      } catch {
        setLoyaltyCustomer(null);
      }
    }, 300);

    return () => clearTimeout(timer);
  }, [mobileNumber]); // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <div className="p-2">
      <div className="mb-2">
        <div className="d-flex align-items-center gap-2">
          <label htmlFor="mobileNumber" className="col-4 small">
            Mobile
          </label>
          <input
            type="text"
            id="mobileNumber"
            className="form-control form-control-sm"
            placeholder="10-digit phone (auto-lookup)"
            onChange={(e) => setMobileNumber(e.target.value)}
            value={mobileNumber}
            required
          />
        </div>
      </div>

      <div className="mb-2">
        <div className="d-flex align-items-center gap-2">
          <label htmlFor="customerName" className="col-4 small">
            Customer
          </label>
          <input
            type="text"
            id="customerName"
            className="form-control form-control-sm"
            placeholder="Customer Name"
            onChange={(e) => setCustomerName(e.target.value)}
            value={customerName}
            required
          />
        </div>
      </div>

      {loyaltyCustomer && (
        <div className="d-flex align-items-center justify-content-between bg-dark border border-warning rounded px-2 py-1 mt-1">
          <span className="small text-warning">
            <i className="bi bi-award me-1"></i>
            {loyaltyCustomer.loyaltyPoints} pts ({loyaltyCustomer.visitCount} visits)
          </span>
          {loyaltyCustomer.loyaltyPoints > 0 && (
            <div className="d-flex align-items-center gap-1">
              <span className="small text-light">Redeem:</span>
              <input
                type="number"
                min={0}
                max={loyaltyCustomer.loyaltyPoints}
                value={redeemPoints}
                onChange={(e) => {
                  const val = Math.max(0, Math.min(loyaltyCustomer.loyaltyPoints, Number(e.target.value) || 0));
                  setRedeemPoints(val);
                }}
                className="form-control form-control-sm"
                style={{ width: "68px", height: "24px" }}
              />
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default CustomerForm;
