import { useContext } from "react";
import { AppContext } from "../../context/AppContext";
import { assets } from "../../assets/assets";
import { formatInrExact } from "../../util/formatCurrency";
import "./ReceiptPopup.css";
import "./Print.css";

const ReceiptPopup = ({ orderDetails, onClose, onPrint, onEmailReceipt, emailStatus = "idle" }) => {
  const { storeSettings } = useContext(AppContext);
  if (!orderDetails) return null;

  const payment = orderDetails.paymentDetails || {};
  const paymentMethod = orderDetails.paymentMethod || "Paid";
  const razorpayOrderId = orderDetails.razorpayOrderId || payment.razorpayOrderId;
  const razorpayPaymentId = orderDetails.razorpayPaymentId || payment.razorpayPaymentId;
  const customerPhone = orderDetails.phoneNumber || orderDetails.mobileNumber;
  const customerEmail = orderDetails.customerEmail;
  const dateValue = orderDetails.createdAt || orderDetails.orderDate || orderDetails.date;
  const receiptDate = dateValue ? new Date(dateValue) : null;
  const validReceiptDate = receiptDate && !Number.isNaN(receiptDate.getTime());
  const isRefunded = payment.status === "REFUNDED";
  const refundedDate = payment.refundedAt ? new Date(payment.refundedAt) : null;
  const validRefundedDate = refundedDate && !Number.isNaN(refundedDate.getTime());

  const storeAddress = (storeSettings?.address || "").trim();
  const storePhone = (storeSettings?.phone || "").trim();
  const storeEmail = (storeSettings?.email || "").trim();

  const totalDiscount = Number(orderDetails.discountAmount) || 0;
  const redeemedPts = Number(orderDetails.loyaltyPointsRedeemed) || 0;
  const pointVal = Number(storeSettings?.loyaltyPointValue) || 1;
  const loyaltyDiscount = redeemedPts > 0
    ? Math.min(totalDiscount, Number((redeemedPts * pointVal).toFixed(2)))
    : 0;
  const promoDiscount = Math.max(0, Number((totalDiscount - loyaltyDiscount).toFixed(2)));

  return (
    <div
      className="receipt-popup-overlay"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose?.();
      }}
    >
      <section className="receipt-popup" role="dialog" aria-modal="true" aria-labelledby="receipt-title">
        <article className="receipt-paper">
          <header className="receipt-store-header">
            <div className="receipt-brand-row">
              <div className="receipt-brand-left">
                <img
                  src={storeSettings?.logoUrl || assets.logo}
                  alt={`${storeSettings?.shopName || "Store"} logo`}
                  className="receipt-logo"
                  onError={(e) => {
                    e.currentTarget.src = assets.logo;
                  }}
                />
                <div className="receipt-brand-copy">
                  <h2 id="receipt-title">{storeSettings?.shopName || "HisabKitab Store"}</h2>
                  {(storeSettings?.tagline || storeSettings?.gstin) && (
                    <p className="receipt-tagline">
                      {[storeSettings?.tagline, storeSettings?.gstin ? `GSTIN: ${storeSettings.gstin}` : ""]
                        .filter(Boolean)
                        .join(" • ")}
                    </p>
                  )}
                </div>
              </div>
              <div className="receipt-top-right">
                <span className={`receipt-type-pill ${isRefunded ? "is-refunded" : ""}`}>
                  {isRefunded ? "REFUND RECEIPT" : orderDetails.offlineQueued ? "OFFLINE QUEUED" : "TAX INVOICE"}
                </span>
                <button
                  type="button"
                  className="receipt-icon-button"
                  onClick={onClose}
                  aria-label="Close receipt"
                >
                  <i className="bi bi-x-lg" aria-hidden="true" />
                </button>
              </div>
            </div>

            <div className="receipt-store-contact" aria-label="Store contact details">
              <div className="receipt-contact-line">
                <i className="bi bi-geo-alt-fill" aria-hidden="true" />
                <span className={storeAddress ? "" : "receipt-missing-field"}>
                  {storeAddress || "Add store address in Settings"}
                </span>
              </div>
              <div className="receipt-contact-pair">
                <span>
                  <i className="bi bi-telephone-fill" aria-hidden="true" />
                  <span className={storePhone ? "" : "receipt-missing-field"}>
                    {storePhone || "Add phone in Settings"}
                  </span>
                </span>
                <span>
                  <i className="bi bi-envelope-fill" aria-hidden="true" />
                  <span className={storeEmail ? "" : "receipt-missing-field"}>
                    {storeEmail || "Add email in Settings"}
                  </span>
                </span>
              </div>
            </div>
          </header>

          <section className="receipt-details" aria-label="Order details">
            <div>
              <span>Receipt #</span>
              <strong>{orderDetails.orderId || "—"}</strong>
            </div>
            {validReceiptDate && (
              <div>
                <span>Date &amp; Time</span>
                <strong>{receiptDate.toLocaleString()}</strong>
              </div>
            )}
            <div>
              <span>Customer</span>
              <strong>
                {orderDetails.customerName || "Walk-in customer"}
                {customerPhone ? ` (${customerPhone})` : ""}
              </strong>
            </div>
            {customerEmail && (
              <div>
                <span>Email</span>
                <strong>{customerEmail}</strong>
              </div>
            )}
            {orderDetails.cashierName && (
              <div>
                <span>Served by</span>
                <strong>{orderDetails.cashierName}</strong>
              </div>
            )}
          </section>

          <div className="receipt-rule receipt-rule-dashed" />

          <section aria-label="Purchased items">
            <div className="receipt-items-head">
              <span>Item</span>
              <span>Qty</span>
              <span>Amount</span>
            </div>
            <div className="receipt-items">
              {(orderDetails.items || []).map((item, index) => {
                const quantity = Number(item.quantity) || 0;
                const unitPrice = Number(item.price) || 0;
                const lineDiscount = Number(item.lineDiscountAmount) || 0;
                const lineTotal = Math.max(0, unitPrice * quantity - lineDiscount);
                return (
                  <div className="receipt-item" key={item.id || item.itemId || `${item.name}-${index}`}>
                    <div className="receipt-item-name">
                      <strong>{item.name || item.itemName || "Item"}</strong>
                      <small>
                        {formatInrExact(unitPrice)} each
                        {Number(item.gstRate) > 0 ? ` • ${item.gstRate}% GST` : ""}
                        {item.hsnCode ? ` • HSN ${item.hsnCode}` : ""}
                        {lineDiscount > 0 ? ` • -${formatInrExact(lineDiscount)} off` : ""}
                      </small>
                    </div>
                    <span className="receipt-item-qty">
                      ×{quantity}{item.unitLabel ? ` ${item.unitLabel}` : ""}
                    </span>
                    <span className="receipt-item-total">{formatInrExact(lineTotal)}</span>
                  </div>
                );
              })}
              {!(orderDetails.items || []).length && (
                <p className="receipt-empty">No item details available.</p>
              )}
            </div>
          </section>

          <div className="receipt-rule receipt-rule-dashed" />

          <section className="receipt-totals" aria-label="Payment totals">
            <div>
              <span>Subtotal</span>
              <span>{formatInrExact(orderDetails.subtotal)}</span>
            </div>
            {promoDiscount > 0 && (
              <div className="receipt-discount">
                <span>Coupon Discount{orderDetails.promoCode ? ` (${orderDetails.promoCode})` : ""}</span>
                <span>−{formatInrExact(promoDiscount)}</span>
              </div>
            )}
            {loyaltyDiscount > 0 && (
              <div className="receipt-discount">
                <span>Loyalty Redeemed ({redeemedPts} pts)</span>
                <span>−{formatInrExact(loyaltyDiscount)}</span>
              </div>
            )}
            <div>
              <span>GST</span>
              <span>{formatInrExact(orderDetails.tax)}</span>
            </div>
            {Math.abs(Number(orderDetails.roundOffAmount) || 0) > 0.001 && (
              <div>
                <span>Round Off</span>
                <span>
                  {Number(orderDetails.roundOffAmount) >= 0
                    ? `+${formatInrExact(orderDetails.roundOffAmount)}`
                    : `−${formatInrExact(Math.abs(Number(orderDetails.roundOffAmount)))}`}
                </span>
              </div>
            )}
            <div className="receipt-grand-total">
              <strong>{isRefunded ? "Refunded Total" : "Total Paid"}</strong>
              <strong>{formatInrExact(orderDetails.grandTotal)}</strong>
            </div>
          </section>

          <section className="receipt-payment">
            <span>Payment Mode</span>
            <strong>{paymentMethod.replaceAll("_", " ")}</strong>
          </section>

          {paymentMethod === "SPLIT" && (
            <div className="receipt-payment-note">
              <span>Cash {formatInrExact(payment.cashAmount)}</span>
              <span>UPI {formatInrExact(payment.upiAmount)}</span>
            </div>
          )}
          {Number(payment.cashTendered) > 0 && (
            <div className="receipt-payment-note">
              <span>Cash received {formatInrExact(payment.cashTendered)}</span>
              {Number(payment.changeReturned) > 0 && (
                <span>Change {formatInrExact(payment.changeReturned)}</span>
              )}
            </div>
          )}

          {isRefunded ? (
            <div className="receipt-refund-banner" role="note">
              <div className="receipt-refund-header">
                <strong>REFUNDED</strong>
                {validRefundedDate && <span>{refundedDate.toLocaleString()}</span>}
              </div>
              <div>{payment.refundReason || "Customer return"}</div>
              {Number(orderDetails.loyaltyPointsEarned) > 0 && (
                <div className="receipt-refund-sub">
                  {orderDetails.loyaltyPointsEarned} loyalty points reverted on refund
                </div>
              )}
            </div>
          ) : (
            Number(orderDetails.loyaltyPointsEarned) > 0 && (
              <p className="receipt-loyalty">
                <i className="bi bi-award" aria-hidden="true" /> You earned{" "}
                {orderDetails.loyaltyPointsEarned} loyalty points
              </p>
            )
          )}

          {(razorpayOrderId || razorpayPaymentId) && (
            <div className="receipt-reference">
              {razorpayOrderId && (
                <div>
                  <span>Payment ref</span>
                  <span>{razorpayOrderId}</span>
                </div>
              )}
              {razorpayPaymentId && (
                <div>
                  <span>Transaction ID</span>
                  <span>{razorpayPaymentId}</span>
                </div>
              )}
            </div>
          )}

          <footer className="receipt-footer">
            <strong>{storeSettings?.receiptFooter || "Thank you for shopping with us!"}</strong>
            <div className="receipt-powered-line">
              <span>Please visit again</span>
              <span>•</span>
              <span className="receipt-powered-brand">
                Powered by
                <img src="/favicon.svg" alt="" className="receipt-powered-logo" />
                <strong>HisabKitab</strong>
              </span>
            </div>
          </footer>
        </article>

        <div className="receipt-modal-actions">
          <button type="button" className="receipt-close-button" onClick={onClose}>
            Close
          </button>
          {customerEmail && !orderDetails.offlineQueued && (
            <button
              type="button"
              className="receipt-email-button"
              onClick={onEmailReceipt}
              disabled={emailStatus === "sending"}
            >
              <i className={`bi ${emailStatus === "sending" ? "bi-arrow-repeat" : "bi-envelope"}`} aria-hidden="true" />
              {emailStatus === "sending" ? "Sending…" : emailStatus === "failed" ? "Retry email" : emailStatus === "sent" ? "Resend receipt" : "Email receipt"}
            </button>
          )}
          <button type="button" className="receipt-print-button" onClick={onPrint}>
            <i className="bi bi-printer" aria-hidden="true" /> Print receipt
          </button>
        </div>
      </section>
    </div>
  );
};

export default ReceiptPopup;
