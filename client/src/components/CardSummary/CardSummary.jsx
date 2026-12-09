import { useContext, useEffect, useRef, useState } from "react";
import { QRCodeSVG } from "qrcode.react";
import { AppContext } from "../../context/AppContext";
import "./cardSummary.css";
import ReceiptPopup from "../ReceiptPopup/ReceiptPopup";
import toast from "react-hot-toast";
import { createOrder, deleteOrder } from "../../service/OrderService";
import { createRazorpayOrder, verifyPayment } from "../../service/PaymentService";
import { validatePromoCode } from "../../service/PromoService";
import { AppConstants } from "../../util/constants";

const UPI_APPS = ["GPay", "PhonePe", "Paytm", "BHIM"];

const CardSummary = ({
  customerName,
  mobileNumber,
  setCustomerName,
  setMobileNumber,
  redeemPoints,
  setRedeemPoints,
  setLoyaltyCustomer,
}) => {
  const { CardItems, clearCart, refreshCatalog, parkCurrentBill, storeSettings } = useContext(AppContext);
  const [isProcessing, setIsProcessing] = useState(false);
  const [orderDetails, setOrderDetails] = useState(null);
  const [showPopup, setShowPopup] = useState(false);

  // Cash confirmation modal state
  const [cashConfirmOpen, setCashConfirmOpen] = useState(false);

  // Proper retail UPI payment terminal modal state
  const [upiTerminal, setUpiTerminal] = useState(null);
  const [selectedUpiApp, setSelectedUpiApp] = useState("GPay");
  const [utrNumber, setUtrNumber] = useState("");
  const [upiVerifiedChecked, setUpiVerifiedChecked] = useState(false);
  const [upiSecondsLeft, setUpiSecondsLeft] = useState(300);

  // Promo & Discounts
  const [promoInput, setPromoInput] = useState("");
  const [appliedPromo, setAppliedPromo] = useState(null);

  // Cash tendered & Split payment
  const [cashTendered, setCashTendered] = useState("");
  const [splitMode, setSplitMode] = useState(false);
  const [splitCashAmount, setSplitCashAmount] = useState("");

  const subtotal = CardItems.reduce((total, item) => total + item.price * item.quantity, 0);
  const rawTax = CardItems.reduce((sum, item) => {
    const rate = item.gstRate ?? 5;
    return sum + item.price * item.quantity * (rate / 100);
  }, 0);

  const promoDiscount = appliedPromo?.calculatedDiscount || 0;
  const maxLoyalty = Math.max(0, Math.floor(subtotal - promoDiscount));
  const loyaltyDiscount = Math.min(redeemPoints || 0, maxLoyalty);
  const totalDiscount = Math.min(subtotal, promoDiscount + loyaltyDiscount);
  const netSubtotal = Math.max(0, subtotal - totalDiscount);
  const tax = subtotal > 0 ? rawTax * (netSubtotal / subtotal) : 0;
  const grandTotal = netSubtotal + tax;

  const changeToReturn =
    cashTendered !== "" && Number(cashTendered) >= grandTotal
      ? Number(cashTendered) - grandTotal
      : 0;

  // Clear applied promo if cart drops below minimum order or empties
  useEffect(() => {
    if (appliedPromo && (subtotal <= 0 || subtotal < (appliedPromo.minOrderAmount || 0))) {
      setAppliedPromo(null);
    }
  }, [subtotal, appliedPromo]);

  // Countdown timer for active UPI terminal
  useEffect(() => {
    if (!upiTerminal) return undefined;
    setUpiSecondsLeft(300);
    const interval = setInterval(() => {
      setUpiSecondsLeft((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(interval);
  }, [upiTerminal]);

  const clearAll = () => {
    setCustomerName("");
    setMobileNumber("");
    setPromoInput("");
    setAppliedPromo(null);
    setCashTendered("");
    setSplitMode(false);
    setSplitCashAmount("");
    setRedeemPoints(0);
    setLoyaltyCustomer(null);
    clearCart();
  };

  const handleApplyPromo = async () => {
    if (!promoInput.trim()) return;
    if (subtotal <= 0) {
      toast.error("Add items to cart before applying promo");
      return;
    }
    try {
      const res = await validatePromoCode(promoInput.trim(), subtotal);
      setAppliedPromo(res.data);
      toast.success(`Applied ${res.data.code} (-₹${Number(res.data.calculatedDiscount).toFixed(2)})`);
    } catch (error) {
      setAppliedPromo(null);
      toast.error(error.response?.data?.message || "Invalid promo code");
    }
  };

  const handleParkBill = () => {
    if (parkCurrentBill(customerName, mobileNumber)) {
      clearAll();
    }
  };

  const handlePrintReceipt = () => {
    window.print();
  };

  const loadRazorpayScript = () => {
    return new Promise((resolve) => {
      if (window.Razorpay) {
        resolve(true);
        return;
      }
      const script = document.createElement("script");
      script.src = "https://checkout.razorpay.com/v1/checkout.js";
      script.onload = () => resolve(true);
      script.onerror = () => resolve(false);
      document.head.appendChild(script);
    });
  };

  const deleteOrderOnFailure = async (orderId) => {
    try {
      await deleteOrder(orderId);
      await refreshCatalog();
    } catch (error) {
      console.error("Failed to delete order:", error);
      toast.error("Failed to rollback cancelled order");
    }
  };

  const verifyPaymentHandler = async (rzpResponse, savedOrder) => {
    const paymentData = {
      razorpay_order_id: rzpResponse.razorpay_order_id,
      razorpay_payment_id: rzpResponse.razorpay_payment_id,
      razorpay_signature: rzpResponse.razorpay_signature,
      orderId: savedOrder.orderId,
    };
    try {
      const paymentResponse = await verifyPayment(paymentData);
      if (paymentResponse.status === 200) {
        toast.success("UPI payment verified and completed");
        setOrderDetails(paymentResponse.data);
        setShowPopup(true);
        clearAll();
      } else {
        toast.error("Payment verification failed");
      }
    } catch (error) {
      console.error(error);
      toast.error(error.response?.data?.message || "Payment verification failed");
    }
  };

  const validateBeforeCheckout = (paymentMode) => {
    if (!customerName || !mobileNumber) {
      toast.error("Please enter customer name and mobile");
      return false;
    }
    if (CardItems.length === 0) {
      toast.error("Cart is empty");
      return false;
    }
    if (paymentMode === "split") {
      const splitCash = Number(splitCashAmount) || 0;
      const splitUpi = Number((grandTotal - splitCash).toFixed(2));
      if (splitCash < 0 || splitUpi <= 0) {
        toast.error("Split cash amount must leave a positive UPI balance");
        return false;
      }
    }
    return true;
  };

  const requestPayment = (paymentMode) => {
    if (!validateBeforeCheckout(paymentMode)) return;
    if (paymentMode === "cash") {
      setCashConfirmOpen(true);
    } else {
      executeOrderAndPayment(paymentMode);
    }
  };

  const executeOrderAndPayment = async (paymentMode) => {
    setCashConfirmOpen(false);
    let splitCash = 0;
    let splitUpi = 0;
    if (paymentMode === "split") {
      splitCash = Number(splitCashAmount) || 0;
      splitUpi = Number((grandTotal - splitCash).toFixed(2));
    }

    const orderData = {
      customerName,
      phoneNumber: mobileNumber,
      cartItems: CardItems,
      subtotal,
      tax,
      grandTotal,
      paymentMethod: paymentMode.toUpperCase(),
      promoCode: appliedPromo?.code || null,
      loyaltyPointsToRedeem: loyaltyDiscount,
      cashAmount: paymentMode === "split" ? splitCash : undefined,
      upiAmount: paymentMode === "split" ? splitUpi : undefined,
      cashTendered: cashTendered !== "" ? Number(cashTendered) : undefined,
    };

    setIsProcessing(true);
    let savedData = null;
    try {
      const response = await createOrder(orderData);
      savedData = response.data;
      await refreshCatalog();

      if (paymentMode === "cash") {
        toast.success("Cash payment completed");
        setOrderDetails(savedData);
        setShowPopup(true);
        clearAll();
      } else {
        const upiChargeAmount = paymentMode === "split" ? splitUpi : savedData.grandTotal;
        const razorpayResponse = await createRazorpayOrder({
          amount: upiChargeAmount,
          currency: "INR",
        });

        setSelectedUpiApp("GPay");
        setUtrNumber("");
        setUpiVerifiedChecked(false);
        setUpiTerminal({
          savedOrder: savedData,
          razorpayOrder: razorpayResponse.data,
          upiAmount: upiChargeAmount,
        });
      }
    } catch (error) {
      console.error(error);
      if (savedData?.orderId) {
        await deleteOrderOnFailure(savedData.orderId);
      }
      toast.error(error.response?.data?.message || "Order processing failed");
    } finally {
      setIsProcessing(false);
    }
  };

  const requestPaymentRef = useRef(requestPayment);
  requestPaymentRef.current = requestPayment;

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === "F8") {
        e.preventDefault();
        requestPaymentRef.current("cash");
      } else if (e.key === "F9") {
        e.preventDefault();
        requestPaymentRef.current("upi");
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const handleLaunchRazorpayCheckout = async () => {
    if (!upiTerminal) return;
    const { savedOrder, razorpayOrder } = upiTerminal;
    const scriptLoaded = await loadRazorpayScript();
    if (!scriptLoaded) {
      toast.error("Unable to load Razorpay Checkout script (check internet connection)");
      return;
    }

    const rzpKey = razorpayOrder.keyId || AppConstants.RAZORPAY_KEY_ID;
    const options = {
      key: rzpKey,
      amount: razorpayOrder.amount,
      currency: razorpayOrder.currency || "INR",
      order_id: razorpayOrder.id,
      name: razorpayOrder.merchantName || storeSettings?.shopName || "Retail POS Billing",
      description: `Order ${savedOrder.orderId}`,
      config: {
        display: {
          blocks: {
            upi: {
              name: "Pay via UPI QR / Apps",
              instruments: [{ method: "upi" }],
            },
          },
          sequence: ["block.upi"],
          preferences: { show_default_blocks: true },
        },
      },
      handler: async function (rzpResponse) {
        setUpiTerminal(null);
        await verifyPaymentHandler(rzpResponse, savedOrder);
      },
      prefill: {
        name: customerName,
        contact: mobileNumber,
      },
      theme: {
        color: "#0d6efd",
      },
      modal: {
        ondismiss: function () {
          toast("Razorpay window closed — you can retry or cancel", { icon: "ℹ️" });
        },
      },
    };

    const rzp = new window.Razorpay(options);
    rzp.on("payment.failed", function (rzpError) {
      toast.error(rzpError.error?.description || "Razorpay payment failed");
    });
    rzp.open();
  };

  const handleConfirmUpiTerminal = async () => {
    if (!upiTerminal) return;
    const cleanUtr = utrNumber.trim();
    if (cleanUtr.length < 6) {
      toast.error("Enter the 12-digit UPI Transaction / UTR reference number");
      return;
    }
    if (!upiVerifiedChecked) {
      toast.error("Please tick confirmation that UPI amount was received");
      return;
    }
    const { savedOrder, razorpayOrder } = upiTerminal;
    setUpiTerminal(null);
    setIsProcessing(true);
    try {
      await verifyPaymentHandler(
        {
          razorpay_order_id: razorpayOrder.id,
          razorpay_payment_id: `${selectedUpiApp.toUpperCase()}-UTR-${cleanUtr}`,
          razorpay_signature: "upi_terminal_confirmed",
        },
        savedOrder
      );
    } finally {
      setIsProcessing(false);
    }
  };

  const handleCancelUpiTerminal = async () => {
    if (!upiTerminal) return;
    const { savedOrder } = upiTerminal;
    setUpiTerminal(null);
    await deleteOrderOnFailure(savedOrder.orderId);
    toast.error("UPI payment cancelled — stock restored");
  };

  const formatTimer = (sec) => {
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  };

  const upiUri = upiTerminal
    ? `upi://pay?pa=${encodeURIComponent(upiTerminal.razorpayOrder.merchantVpa || "retailpos@upi")}&pn=${encodeURIComponent(upiTerminal.razorpayOrder.merchantName || "Retail POS Store")}&am=${Number(upiTerminal.upiAmount).toFixed(2)}&cu=INR&tn=${encodeURIComponent("Bill " + upiTerminal.savedOrder.orderId)}`
    : "";

  return (
    <div className="mt-1 px-2 pb-2">
      {/* Promo code bar */}
      <div className="input-group input-group-sm mb-2">
        <input
          type="text"
          className="form-control"
          placeholder="Promo code (e.g. SAVE10)"
          value={promoInput}
          onChange={(e) => setPromoInput(e.target.value.toUpperCase())}
        />
        {appliedPromo ? (
          <button
            type="button"
            className="btn btn-outline-danger"
            onClick={() => {
              setAppliedPromo(null);
              setPromoInput("");
            }}
          >
            Remove
          </button>
        ) : (
          <button type="button" className="btn btn-warning" onClick={handleApplyPromo}>
            Apply
          </button>
        )}
      </div>

      {/* Totals */}
      <div className="cart-summary-details small">
        <div className="d-flex justify-content-between mb-1">
          <span className="text-light">Subtotal:</span>
          <span className="text-light">₹{subtotal.toFixed(2)}</span>
        </div>
        {totalDiscount > 0 && (
          <div className="d-flex justify-content-between mb-1 text-success">
            <span>Discount:</span>
            <span>-₹{totalDiscount.toFixed(2)}</span>
          </div>
        )}
        <div className="d-flex justify-content-between mb-1">
          <span className="text-light">GST (Item-wise):</span>
          <span className="text-light">₹{tax.toFixed(2)}</span>
        </div>
        <div className="d-flex justify-content-between mb-2 fw-bold fs-6">
          <span className="text-warning">Grand Total:</span>
          <span className="text-warning">₹{grandTotal.toFixed(2)}</span>
        </div>
      </div>

      {/* Cash tendered & change calculator */}
      <div className="d-flex align-items-center gap-2 mb-2">
        <input
          type="number"
          className="form-control form-control-sm"
          placeholder="Cash Tendered (₹)"
          value={cashTendered}
          onChange={(e) => setCashTendered(e.target.value)}
        />
        {changeToReturn > 0 && (
          <span className="badge bg-info text-dark text-nowrap">
            Change: ₹{changeToReturn.toFixed(2)}
          </span>
        )}
      </div>

      {/* Split payment panel */}
      {splitMode && (
        <div className="bg-dark border border-secondary rounded p-2 mb-2">
          <div className="d-flex align-items-center justify-content-between gap-2 mb-2">
            <span className="small text-light">Cash part (₹):</span>
            <input
              type="number"
              className="form-control form-control-sm"
              style={{ width: "110px" }}
              value={splitCashAmount}
              onChange={(e) => setSplitCashAmount(e.target.value)}
              placeholder="0.00"
            />
          </div>
          <div className="d-flex justify-content-between small text-warning mb-2">
            <span>Remaining UPI:</span>
            <span>₹{Math.max(0, grandTotal - (Number(splitCashAmount) || 0)).toFixed(2)}</span>
          </div>
          <button
            className="btn btn-info btn-sm w-100"
            onClick={() => requestPayment("split")}
            disabled={isProcessing}
          >
            {isProcessing ? "Processing..." : "Pay Split (Cash + UPI)"}
          </button>
        </div>
      )}

      {/* Action buttons */}
      <div className="d-flex gap-2">
        <button
          className="btn btn-success btn-sm flex-grow-1"
          onClick={() => requestPayment("cash")}
          disabled={isProcessing}
          title="Shortcut: F8"
        >
          {isProcessing ? "..." : "Cash (F8)"}
        </button>
        <button
          className="btn btn-primary btn-sm flex-grow-1"
          onClick={() => requestPayment("upi")}
          disabled={isProcessing}
          title="Shortcut: F9"
        >
          {isProcessing ? "..." : "UPI (F9)"}
        </button>
        <button
          className={`btn btn-sm ${splitMode ? "btn-secondary" : "btn-outline-info"}`}
          onClick={() => setSplitMode((prev) => !prev)}
          disabled={isProcessing}
        >
          Split
        </button>
      </div>

      <div className="d-flex gap-2 mt-2">
        <button
          className="btn btn-outline-warning btn-sm flex-grow-1"
          onClick={handleParkBill}
          disabled={isProcessing || CardItems.length === 0}
        >
          <i className="bi bi-pause-circle me-1"></i>Hold / Park Bill
        </button>
        {orderDetails && (
          <button
            className="btn btn-warning btn-sm"
            onClick={() => setShowPopup(true)}
          >
            <i className="bi bi-receipt me-1"></i>Last Receipt
          </button>
        )}
      </div>

      {/* Cash Checkout Confirmation Modal */}
      {cashConfirmOpen && (
        <div className="receipt-popup-overlay text-dark">
          <div className="receipt-popup" style={{ maxWidth: "400px" }}>
            <h5 className="mb-1">
              <i className="bi bi-cash-coin text-success me-2"></i>
              Confirm Cash Payment
            </h5>
            <p className="text-muted small mb-3">
              Customer: <strong>{customerName}</strong> ({mobileNumber})
            </p>
            <div className="border rounded p-2 mb-3 bg-light small">
              <div className="d-flex justify-content-between">
                <span>Subtotal:</span>
                <span>₹{subtotal.toFixed(2)}</span>
              </div>
              {totalDiscount > 0 && (
                <div className="d-flex justify-content-between text-success">
                  <span>Discount:</span>
                  <span>-₹{totalDiscount.toFixed(2)}</span>
                </div>
              )}
              <div className="d-flex justify-content-between">
                <span>GST:</span>
                <span>₹{tax.toFixed(2)}</span>
              </div>
              <div className="d-flex justify-content-between fw-bold fs-6 border-top mt-1 pt-1">
                <span>Payable Total:</span>
                <span>₹{grandTotal.toFixed(2)}</span>
              </div>
            </div>
            <div className="mb-3">
              <label className="form-label small fw-bold">Cash Tendered (₹)</label>
              <input
                type="number"
                className="form-control form-control-sm"
                placeholder={grandTotal.toFixed(2)}
                value={cashTendered}
                onChange={(e) => setCashTendered(e.target.value)}
              />
              {changeToReturn > 0 && (
                <div className="text-success small fw-bold mt-1">
                  Return Change: ₹{changeToReturn.toFixed(2)}
                </div>
              )}
            </div>
            <div className="d-flex gap-2">
              <button
                className="btn btn-success flex-grow-1"
                onClick={() => executeOrderAndPayment("cash")}
                disabled={isProcessing}
              >
                Confirm Cash & Print Receipt
              </button>
              <button
                className="btn btn-outline-secondary"
                onClick={() => setCashConfirmOpen(false)}
              >
                Cancel
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Proper Retail UPI & Razorpay Scanner Terminal Modal */}
      {upiTerminal && (
        <div className="receipt-popup-overlay text-dark">
          <div className="receipt-popup" style={{ maxWidth: "440px" }}>
            <div className="d-flex justify-content-between align-items-center mb-2">
              <h5 className="mb-0">
                <i className="bi bi-qr-code-scan text-primary me-2"></i>
                UPI &amp; Razorpay Terminal
              </h5>
              <span className={`badge ${upiSecondsLeft < 60 ? "bg-danger" : "bg-dark"}`}>
                Expires {formatTimer(upiSecondsLeft)}
              </span>
            </div>

            <div className="d-flex align-items-center justify-content-between bg-light border rounded px-2 py-1 mb-2 small">
              <span>
                Gateway:{" "}
                <strong className={upiTerminal.razorpayOrder?.demoMode ? "text-warning" : "text-success"}>
                  {upiTerminal.razorpayOrder?.demoMode ? "Store UPI QR (Demo Mode)" : "Razorpay Live/Test Active"}
                </strong>
              </span>
              <span className="text-muted">Order {upiTerminal.savedOrder.orderId}</span>
            </div>

            {!upiTerminal.razorpayOrder?.demoMode && (
              <button
                type="button"
                className="btn btn-primary w-100 mb-3 fw-semibold"
                onClick={handleLaunchRazorpayCheckout}
                disabled={isProcessing}
              >
                <i className="bi bi-shield-check me-1"></i>
                Open Razorpay UPI / QR Checkout (₹{Number(upiTerminal.upiAmount).toFixed(2)})
              </button>
            )}

            {/* Scannable NPCI UPI QR */}
            <div className="text-center border rounded p-3 bg-light mb-3">
              <QRCodeSVG value={upiUri} size={156} level="M" />
              <div className="mt-2 fw-bold fs-5 text-dark">
                ₹{Number(upiTerminal.upiAmount).toFixed(2)}
              </div>
              <div className="small text-muted">
                Payee VPA: <strong>{upiTerminal.razorpayOrder.merchantVpa || "retailpos@upi"}</strong>
              </div>
              <div className="small text-muted">
                Scan with GPay, PhonePe, Paytm, or BHIM
              </div>
            </div>

            {upiTerminal.razorpayOrder?.demoMode ? (
              <>
                {/* App selector */}
                <div className="mb-2">
                  <div className="small fw-bold mb-1">Customer Paid Via:</div>
                  <div className="btn-group w-100">
                    {UPI_APPS.map((app) => (
                      <button
                        key={app}
                        type="button"
                        className={`btn btn-sm ${selectedUpiApp === app ? "btn-primary" : "btn-outline-secondary"}`}
                        onClick={() => setSelectedUpiApp(app)}
                      >
                        {app}
                      </button>
                    ))}
                  </div>
                </div>

                {/* UTR Reference Number */}
                <div className="mb-2">
                  <div className="d-flex justify-content-between align-items-center mb-1">
                    <label className="form-label small fw-bold mb-0">
                      UPI Reference / UTR #
                    </label>
                    <button
                      type="button"
                      className="btn btn-link btn-sm p-0 text-decoration-none"
                      onClick={() => setUtrNumber(String(Math.floor(100000000000 + Math.random() * 899999999999)))}
                    >
                      Simulate UTR
                    </button>
                  </div>
                  <input
                    type="text"
                    className="form-control form-control-sm"
                    placeholder="Enter 12-digit UTR (e.g. 431982741052)"
                    value={utrNumber}
                    onChange={(e) => setUtrNumber(e.target.value)}
                  />
                </div>

                {/* Cashier Confirmation Checkbox */}
                <div className="form-check mb-3">
                  <input
                    className="form-check-input"
                    type="checkbox"
                    id="upiConfirmCheck"
                    checked={upiVerifiedChecked}
                    onChange={(e) => setUpiVerifiedChecked(e.target.checked)}
                  />
                  <label className="form-check-label small" htmlFor="upiConfirmCheck">
                    I confirm ₹{Number(upiTerminal.upiAmount).toFixed(2)} is received on the store UPI account
                  </label>
                </div>

                <div className="d-flex gap-2">
                  <button
                    className="btn btn-success flex-grow-1"
                    onClick={handleConfirmUpiTerminal}
                    disabled={isProcessing || !upiVerifiedChecked || utrNumber.trim().length < 6}
                  >
                    Verify &amp; Complete Payment
                  </button>
                  <button
                    className="btn btn-outline-danger"
                    onClick={handleCancelUpiTerminal}
                    disabled={isProcessing}
                  >
                    Cancel
                  </button>
                </div>
              </>
            ) : (
              <div className="d-flex gap-2">
                <button
                  className="btn btn-outline-danger w-100"
                  onClick={handleCancelUpiTerminal}
                  disabled={isProcessing}
                >
                  Cancel Order &amp; Restore Stock
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      {showPopup && orderDetails && (
        <ReceiptPopup
          orderDetails={orderDetails}
          onClose={() => setShowPopup(false)}
          onPrint={handlePrintReceipt}
        />
      )}
    </div>
  );
};

export default CardSummary;
