import { useContext } from "react";
import { AppContext } from "../../context/AppContext";
import "./ReceiptPopup.css";
import "./Print.css";

const ReceiptPopup = ({ orderDetails, onClose, onPrint }) => {
  const { storeSettings } = useContext(AppContext);
  if (!orderDetails) return null;

  const payment = orderDetails.paymentDetails || {};
  const rzpOrderId = orderDetails.razorpayOrderId || payment.razorpayOrderId;
  const rzpPaymentId = orderDetails.razorpayPaymentId || payment.razorpayPaymentId;

  return (
    <div className="receipt-popup-overlay text-dark">
      <div className="receipt-popup">
        <div className="text-center mb-2">
          {storeSettings?.logoUrl ? (
            <img src={storeSettings.logoUrl} alt={storeSettings.shopName} height={46} className="rounded mb-1" />
          ) : (
            <i className="bi bi-check-circle-fill text-success fs-1"></i>
          )}
        </div>
        <h4 className="text-center mb-0">{storeSettings?.shopName || "Retail POS Store"}</h4>
        <p className="text-center text-muted small mb-1">
          {storeSettings?.address || "Tax Invoice / Retail Receipt"}
        </p>
        {(storeSettings?.gstin || storeSettings?.phone) && (
          <p className="text-center text-muted small mb-2">
            {storeSettings?.gstin ? `GSTIN: ${storeSettings.gstin}` : ""}
            {storeSettings?.gstin && storeSettings?.phone ? " • " : ""}
            {storeSettings?.phone ? `Ph: ${storeSettings.phone}` : ""}
          </p>
        )}

        <p className="mb-1"><strong>Order ID:</strong> {orderDetails.orderId}</p>
        <p className="mb-1"><strong>Customer:</strong> {orderDetails.customerName}</p>
        <p className="mb-1"><strong>Phone:</strong> {orderDetails.phoneNumber}</p>
        {orderDetails.cashierEmail && (
          <p className="mb-1 small text-muted"><strong>Cashier:</strong> {orderDetails.cashierEmail}</p>
        )}
        <hr className="my-2" />

        <h6 className="mb-2">Items Ordered</h6>
        <div className="cart-items-scrollable">
          {(orderDetails.items || []).map((item, index) => (
            <div key={index} className="d-flex justify-content-between mb-1 small">
              <span>
                {item.name} ×{item.quantity}
                {item.gstRate ? ` (${item.gstRate}% GST)` : ""}
              </span>
              <span>₹{(item.price * item.quantity).toFixed(2)}</span>
            </div>
          ))}
        </div>
        <hr className="my-2" />

        <div className="d-flex justify-content-between mb-1">
          <span><strong>Subtotal:</strong></span>
          <span>₹{Number(orderDetails.subtotal || 0).toFixed(2)}</span>
        </div>

        {Number(orderDetails.discountAmount || 0) > 0 && (
          <div className="d-flex justify-content-between mb-1 text-success">
            <span>
              <strong>Discount{orderDetails.promoCode ? ` (${orderDetails.promoCode})` : ""}:</strong>
            </span>
            <span>-₹{Number(orderDetails.discountAmount).toFixed(2)}</span>
          </div>
        )}

        <div className="d-flex justify-content-between mb-1">
          <span><strong>Total GST:</strong></span>
          <span>₹{Number(orderDetails.tax || 0).toFixed(2)}</span>
        </div>

        <div className="d-flex justify-content-between mb-3 fs-5">
          <span><strong>Grand Total:</strong></span>
          <span><strong>₹{Number(orderDetails.grandTotal || 0).toFixed(2)}</strong></span>
        </div>

        <p className="mb-1">
          <strong>Payment Method:</strong> {orderDetails.paymentMethod}
        </p>

        {orderDetails.paymentMethod === "SPLIT" && (
          <p className="mb-1 small">
            Cash: ₹{Number(payment.cashAmount || 0).toFixed(2)} • UPI: ₹{Number(payment.upiAmount || 0).toFixed(2)}
          </p>
        )}

        {Number(payment.cashTendered || 0) > 0 && (
          <p className="mb-1 small">
            Cash Tendered: ₹{Number(payment.cashTendered).toFixed(2)} • Change: ₹{Number(payment.changeReturned || 0).toFixed(2)}
          </p>
        )}

        {Number(orderDetails.loyaltyPointsEarned || 0) > 0 && (
          <p className="mb-1 small text-success">
            <i className="bi bi-award me-1"></i>
            Earned {orderDetails.loyaltyPointsEarned} loyalty point(s)
          </p>
        )}

        {(orderDetails.paymentMethod === "UPI" || orderDetails.paymentMethod === "SPLIT") && rzpPaymentId && (
          <div className="small text-muted mt-2">
            {rzpOrderId && <div><strong>UPI Ref:</strong> {rzpOrderId}</div>}
            <div><strong>Transaction ID:</strong> {rzpPaymentId}</div>
          </div>
        )}

        <p className="text-center text-muted small mt-3 mb-0">
          {storeSettings?.receiptFooter || "Thank you for shopping with us!"}
        </p>

        <div className="d-flex justify-content-end gap-2 mt-3">
          <button className="btn btn-warning btn-sm" onClick={onPrint}>
            <i className="bi bi-printer me-1"></i>Print Receipt
          </button>
          <button className="btn btn-danger btn-sm" onClick={onClose}>
            Close
          </button>
        </div>
      </div>
    </div>
  );
};

export default ReceiptPopup;
