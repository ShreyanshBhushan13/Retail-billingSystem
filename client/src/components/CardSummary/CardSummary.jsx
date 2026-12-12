import { useContext, useEffect, useRef, useState } from "react";
import { QRCodeSVG } from "qrcode.react";
import { AppContext } from "../../context/AppContext";
import { isValidIndianMobile } from "../../util/indianPhone";
import "./CardSummary.css";
import ReceiptPopup from "../ReceiptPopup/ReceiptPopup";
import toast from "react-hot-toast";
import { createOrder, deleteOrder, sendOrderReceipt } from "../../service/OrderService";
import { createRazorpayOrder, verifyPayment } from "../../service/PaymentService";
import { validatePromoCode } from "../../service/PromoService";
import { AppConstants } from "../../util/constants";
import { getStoreLoyaltyPolicy, estimateEarnedLoyaltyPoints } from "../../util/loyaltyConfig";

const UPI_APPS = ["GPay", "PhonePe", "Paytm", "BHIM"];
const formatRupees = (amount) => new Intl.NumberFormat("en-IN", {
  style: "currency",
  currency: "INR",
  minimumFractionDigits: 2,
}).format(Number(amount) || 0);

const CardSummary = ({
  customerName,
  mobileNumber,
  customerEmail,
  setCustomerName,
  setMobileNumber,
  setCustomerEmail,
  redeemPoints,
  setRedeemPoints,
  setLoyaltyCustomer,
}) => {
  const {
    CardItems,
    clearCart,
    refreshCatalog,
    parkCurrentBill,
    storeSettings,
    isOnline,
    queueOfflineOrder,
    currentUser,
  } = useContext(AppContext);
  const [isProcessing, setIsProcessing] = useState(false);
  const [orderDetails, setOrderDetails] = useState(null);
  const [showPopup, setShowPopup] = useState(false);
  const [receiptEmailStatus, setReceiptEmailStatus] = useState("idle");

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

  // Cash tendered & Split payment & Round-off
  const [cashTendered, setCashTendered] = useState("");
  const [splitMode, setSplitMode] = useState(false);
  const [splitCashAmount, setSplitCashAmount] = useState("");
  const [applyRoundOff, setApplyRoundOff] = useState(true);

  const subtotal = CardItems.reduce((total, item) => {
    const gross = item.price * item.quantity;
    const lineDisc = Math.min(gross, Math.max(0, Number(item.lineDiscountAmount) || 0));
    return total + (gross - lineDisc);
  }, 0);
  const rawTax = CardItems.reduce((sum, item) => {
    const gross = item.price * item.quantity;
    const lineDisc = Math.min(gross, Math.max(0, Number(item.lineDiscountAmount) || 0));
    const rate = item.gstRate ?? 5;
    return sum + (gross - lineDisc) * (rate / 100);
  }, 0);

  const promoDiscount = appliedPromo?.calculatedDiscount || 0;
  const loyaltyPolicy = getStoreLoyaltyPolicy(storeSettings);
  const { active: loyaltyEnabled, pointValue: loyaltyPointValue } = loyaltyPolicy;
  const maxRedeemablePoints = loyaltyEnabled
    ? Math.max(0, Math.floor((subtotal - promoDiscount) / loyaltyPointValue))
    : 0;
  const redeemedPointsCount = Math.min(redeemPoints || 0, maxRedeemablePoints);
  const loyaltyDiscount = Number((redeemedPointsCount * loyaltyPointValue).toFixed(2));
  const totalDiscount = Math.min(subtotal, promoDiscount + loyaltyDiscount);
  const netSubtotal = Math.max(0, subtotal - totalDiscount);
  const tax = subtotal > 0 ? rawTax * (netSubtotal / subtotal) : 0;
  const rawGrandTotal = netSubtotal + tax;
  const roundedGrandTotal = Math.round(rawGrandTotal);
  const roundOffAmount = applyRoundOff ? Number((roundedGrandTotal - rawGrandTotal).toFixed(2)) : 0;
  const grandTotal = applyRoundOff ? roundedGrandTotal : rawGrandTotal;
  const estimatedLoyaltyPoints = estimateEarnedLoyaltyPoints(loyaltyPolicy, grandTotal);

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
    setCustomerEmail("");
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
    if (parkCurrentBill(customerName, mobileNumber, customerEmail)) {
      clearAll();
    }
  };

  const handlePrintReceipt = () => {
    window.print();
  };

  const emailReceiptInBackground = (orderId, receiptEmail = customerEmail) => {
    if (!orderId || !receiptEmail) return;
    setReceiptEmailStatus("sending");
    sendOrderReceipt(orderId)
      .then(() => {
        setReceiptEmailStatus("sent");
        const recipient = receiptEmail.includes("@") ? receiptEmail : `${receiptEmail}@gmail.com`;
        toast.success(`Receipt sent to ${recipient}`);
      })
      .catch((error) => {
        setReceiptEmailStatus("failed");
        toast.error(error.response?.data?.message || "Bill completed, but the receipt email could not be sent.");
      });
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
        emailReceiptInBackground(paymentResponse.data.orderId);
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
    if (!customerName?.trim() || !mobileNumber || !customerEmail) {
      toast.error("Please enter customer name, mobile number, and Gmail address");
      return false;
    }
    if (!isValidIndianMobile(mobileNumber)) {
      document.getElementById("mobileNumber")?.reportValidity();
      return false;
    }
    const gmailUsername = customerEmail.trim();
    if (!/^[a-z0-9.]+(?:\+[a-z0-9._-]+)?$/i.test(gmailUsername)
        || gmailUsername.startsWith(".") || gmailUsername.endsWith(".") || gmailUsername.includes("..")) {
      toast.error("Enter a valid Gmail address");
      document.getElementById("customerEmail")?.focus();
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
      customerEmail: `${customerEmail.trim().toLowerCase()}@gmail.com`,
      cartItems: CardItems.map((item) => ({
        itemId: item.itemId,
        name: item.name,
        price: item.price,
        quantity: item.quantity,
        soldInPack: Boolean(item.soldInPack),
        ...(item.customUnitPrice !== undefined ? { customUnitPrice: item.customUnitPrice } : {}),
        ...(Number(item.lineDiscountAmount) > 0 ? { lineDiscountAmount: Number(item.lineDiscountAmount) } : {}),
      })),
      subtotal,
      tax,
      grandTotal,
      applyRoundOff,
      paymentMethod: paymentMode.toUpperCase(),
      promoCode: appliedPromo?.code || null,
      loyaltyPointsToRedeem: redeemedPointsCount,
      cashAmount: paymentMode === "split" ? splitCash : undefined,
      upiAmount: paymentMode === "split" ? splitUpi : undefined,
      cashTendered: cashTendered !== "" ? Number(cashTendered) : undefined,
    };

    const buildOfflinePreview = () => ({
      orderId: `OFF-${Date.now().toString().slice(-6)}`,
      offlineQueued: true,
      customerName: customerName || "Walk-in Customer",
      phoneNumber: mobileNumber || "",
      customerEmail: `${customerEmail.trim().toLowerCase()}@gmail.com`,
      cashierName: currentUser?.name || "Cashier",
      createdAt: new Date().toISOString(),
      paymentMethod: paymentMode.toUpperCase(),
      subtotal,
      discountAmount: totalDiscount,
      tax,
      roundOffAmount,
      grandTotal,
      loyaltyPointsEarned: estimatedLoyaltyPoints,
      paymentDetails: {
        status: "COMPLETED",
        cashAmount: paymentMode === "split" ? splitCash : paymentMode === "cash" ? grandTotal : 0,
        upiAmount: paymentMode === "split" ? splitUpi : paymentMode === "upi" ? grandTotal : 0,
        cashTendered: cashTendered !== "" ? Number(cashTendered) : grandTotal,
        changeReturned: changeToReturn,
      },
      items: CardItems.map((item) => {
        const hasPack = Boolean(item.packUnit && Number(item.unitsPerPack) > 1);
        const mult = item.soldInPack && hasPack ? Number(item.unitsPerPack) : 1;
        return {
          itemId: item.itemId,
          name: item.name,
          hsnCode: item.hsnCode,
          price: item.price,
          quantity: item.quantity,
          gstRate: item.gstRate ?? 5,
          lineDiscountAmount: Number(item.lineDiscountAmount) || 0,
          unitLabel: item.soldInPack && hasPack ? item.packUnit : (item.baseUnit || "pcs"),
          packMultiplier: mult,
        };
      }),
    });

    if (!isOnline) {
      try {
        const preview = buildOfflinePreview();
        await queueOfflineOrder(orderData, preview);
        toast.success("Saved offline — will auto-sync when internet returns");
        setOrderDetails(preview);
        setShowPopup(true);
        clearAll();
      } catch {
        toast.error("Could not queue offline bill");
      }
      return;
    }

    setIsProcessing(true);
    let savedData = null;
    try {
      const response = await createOrder(orderData);
      savedData = response.data;
      await refreshCatalog();

      if (paymentMode === "cash") {
        toast.success("Cash payment completed");
        emailReceiptInBackground(savedData.orderId);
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
      if (!error.response) {
        try {
          const preview = buildOfflinePreview();
          await queueOfflineOrder(orderData, preview);
          toast.success("Network unreachable — bill queued offline for auto-sync");
          setOrderDetails(preview);
          setShowPopup(true);
          clearAll();
          return;
        } catch {
          // fall through to error toast
        }
      }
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
    <div className="pos-checkout-summary mt-1 px-2 pb-2">
      <div className="pos-checkout-scroll">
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
        {promoDiscount > 0 && (
          <div className="d-flex justify-content-between mb-1 text-success">
            <span>Coupon ({appliedPromo?.code || "Promo"}):</span>
            <span>-₹{Math.min(subtotal, promoDiscount).toFixed(2)}</span>
          </div>
        )}
        {loyaltyDiscount > 0 && (
          <div className="d-flex justify-content-between mb-1 text-success">
            <span>Loyalty ({redeemedPointsCount} pts):</span>
            <span>-₹{Math.min(Math.max(0, subtotal - promoDiscount), loyaltyDiscount).toFixed(2)}</span>
          </div>
        )}
        <div className="d-flex justify-content-between mb-1">
          <span className="text-light">GST (Item-wise):</span>
          <span className="text-light">₹{tax.toFixed(2)}</span>
        </div>
        <div className="d-flex justify-content-between align-items-center mb-1">
          <label className="form-check-label text-secondary d-flex align-items-center gap-1" style={{ cursor: "pointer" }}>
            <input
              type="checkbox"
              className="form-check-input mt-0"
              checked={applyRoundOff}
              onChange={(e) => setApplyRoundOff(e.target.checked)}
            />
            <span>Round Off:</span>
          </label>
          <span className="text-secondary">
            {roundOffAmount >= 0 ? `+₹${roundOffAmount.toFixed(2)}` : `-₹${Math.abs(roundOffAmount).toFixed(2)}`}
          </span>
        </div>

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

      <div className="d-flex gap-2 mt-2 pos-secondary-actions">
        <button
          className="btn btn-outline-warning btn-sm flex-grow-1"
          onClick={handleParkBill}
          disabled={isProcessing || CardItems.length === 0}
        >
          <i className="bi bi-pause-circle me-1"></i>Hold / Park Bill
        </button>
        {orderDetails && (
          <button className="btn btn-warning btn-sm" onClick={() => setShowPopup(true)}>
            <i className="bi bi-receipt me-1"></i>Last Receipt
          </button>
        )}
      </div>

      </div>

      {/* Action buttons */}
      <div className="pos-payment-actions">
        <div className="pos-checkout-grand-total">
          <span>Grand total</span>
          <strong>₹{grandTotal.toFixed(2)}</strong>
        </div>
        <div className="pos-cash-received-row">
          <input
            type="number"
            className="form-control form-control-sm"
            placeholder="Cash received (optional)"
            aria-label="Cash received"
            value={cashTendered}
            onChange={(event) => setCashTendered(event.target.value)}
          />
          {changeToReturn > 0 && <span>Change {formatRupees(changeToReturn)}</span>}
        </div>
        <div className="pos-payment-buttons">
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

      </div>

      {/* Cash Checkout Confirmation Modal */}
      {cashConfirmOpen && (
        <div className="cash-confirm-overlay" role="presentation" onMouseDown={(event) => {
          if (event.target === event.currentTarget && !isProcessing) setCashConfirmOpen(false);
        }}>
          <section className="cash-confirm-modal" role="dialog" aria-modal="true" aria-labelledby="cash-confirm-title">
            <header className="cash-confirm-header">
              <span className="cash-confirm-icon"><i className="bi bi-cash-coin" aria-hidden="true" /></span>
              <div className="cash-confirm-heading">
                <p>CHECKOUT</p>
                <h2 id="cash-confirm-title">Confirm cash payment</h2>
                <span>Review the amount and enter cash received.</span>
              </div>
              <button type="button" className="cash-confirm-close" onClick={() => setCashConfirmOpen(false)} disabled={isProcessing} aria-label="Close payment confirmation">
                <i className="bi bi-x-lg" aria-hidden="true" />
              </button>
            </header>

            <div className="cash-confirm-customer">
              <span className="cash-customer-avatar"><i className="bi bi-person" aria-hidden="true" /></span>
              <span className="cash-customer-info"><small>Customer</small><strong>{customerName || "Walk-in customer"}</strong></span>
              <span className="cash-customer-phone">{mobileNumber}</span>
            </div>

            <div className="cash-confirm-summary">
              <div><span>Subtotal</span><strong>{formatRupees(subtotal)}</strong></div>
              {totalDiscount > 0 && <div className="cash-summary-discount"><span>Discount</span><strong>−{formatRupees(totalDiscount)}</strong></div>}
              <div><span>GST</span><strong>{formatRupees(tax)}</strong></div>
              <div className="cash-summary-total"><span>Amount due</span><strong>{formatRupees(grandTotal)}</strong></div>
            </div>

            <div className="cash-confirm-entry">
              <div className="cash-entry-label-row">
                <label htmlFor="cash-tendered-input">Cash received</label>
                <button type="button" className="cash-exact-button" onClick={() => setCashTendered(grandTotal.toFixed(2))}>Exact amount</button>
              </div>
              <div className="cash-entry-control">
                <span aria-hidden="true">₹</span>
                <input
                  id="cash-tendered-input"
                  type="number"
                  min="0"
                  step="0.01"
                  inputMode="decimal"
                  placeholder={grandTotal.toFixed(2)}
                  value={cashTendered}
                  onChange={(event) => setCashTendered(event.target.value)}
                  aria-describedby="cash-change-message"
                />
              </div>
              <div id="cash-change-message" className={`cash-change-message${cashTendered !== "" && Number(cashTendered) < grandTotal ? " cash-change-short" : ""}`} aria-live="polite">
                {cashTendered === "" ? "Optional: enter the amount received to calculate change." : Number(cashTendered) < grandTotal ? `Short by ${formatRupees(grandTotal - Number(cashTendered))}` : `Change to return: ${formatRupees(changeToReturn)}`}
              </div>
            </div>

            <footer className="cash-confirm-actions">
              <button type="button" className="cash-cancel-button" onClick={() => setCashConfirmOpen(false)} disabled={isProcessing}>Cancel</button>
              <button type="button" className="cash-submit-button" onClick={() => executeOrderAndPayment("cash")} disabled={isProcessing || (cashTendered !== "" && Number(cashTendered) < grandTotal)}>
                {isProcessing ? <><span className="spinner-border spinner-border-sm" aria-hidden="true" /> Processing…</> : <><i className="bi bi-check2-circle" aria-hidden="true" /> Confirm payment</>}
              </button>
            </footer>
            <p className="cash-confirm-secure"><i className="bi bi-printer" aria-hidden="true" /> Receipt will be ready to print after payment.</p>
          </section>
        </div>
      )}
      {/* Proper Retail UPI & Razorpay Scanner Terminal Modal */}
      {upiTerminal && (
        <div className="receipt-popup-overlay text-dark p-3">
          <div
            className="receipt-popup p-0 d-flex flex-column"
            style={{ maxWidth: "440px", width: "100%", maxHeight: "92vh", overflow: "hidden", borderRadius: "16px" }}
          >
            <div className="d-flex justify-content-between align-items-center px-3 py-2 border-bottom bg-white" style={{ flexShrink: 0 }}>
              <h6 className="mb-0 fw-bold">
                <i className="bi bi-qr-code-scan text-primary me-2"></i>
                UPI &amp; Razorpay Terminal
              </h6>
              <span className={`badge ${upiSecondsLeft < 60 ? "bg-danger" : "bg-dark"}`}>
                Expires {formatTimer(upiSecondsLeft)}
              </span>
            </div>

            <div className="p-3 overflow-y-auto flex-grow-1">
              <div className="d-flex align-items-center justify-content-between bg-light border rounded px-2 py-1 mb-2" style={{ fontSize: "0.78rem" }}>
                <span>
                  Gateway:{" "}
                  <strong className={upiTerminal.razorpayOrder?.demoMode ? "text-warning" : "text-success"}>
                    {upiTerminal.razorpayOrder?.demoMode ? "Store UPI QR (Demo)" : "Razorpay Active"}
                  </strong>
                </span>
                <span className="text-muted text-truncate ms-2" style={{ maxWidth: "150px" }}>
                  {upiTerminal.savedOrder.orderId}
                </span>
              </div>

              {!upiTerminal.razorpayOrder?.demoMode && (
                <button
                  type="button"
                  className="btn btn-primary btn-sm w-100 mb-2 fw-semibold"
                  onClick={handleLaunchRazorpayCheckout}
                  disabled={isProcessing}
                >
                  <i className="bi bi-shield-check me-1"></i>
                  Open Razorpay UPI / QR Checkout (₹{Number(upiTerminal.upiAmount).toFixed(2)})
                </button>
              )}

              {/* Scannable NPCI UPI QR */}
              <div className="text-center border rounded p-2 bg-light mb-2">
                <QRCodeSVG value={upiUri} size={128} level="M" />
                <div className="mt-1 fw-bold fs-5 text-dark">
                  ₹{Number(upiTerminal.upiAmount).toFixed(2)}
                </div>
                <div className="text-muted" style={{ fontSize: "0.76rem" }}>
                  Payee VPA: <strong>{upiTerminal.razorpayOrder.merchantVpa || "retailpos@upi"}</strong> • Scan with GPay, PhonePe, Paytm, BHIM
                </div>
              </div>

              {upiTerminal.razorpayOrder?.demoMode && (
                <>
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

                  <div className="form-check mb-1">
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
                </>
              )}
            </div>

            <div className="px-3 py-2 border-top bg-white d-flex gap-2" style={{ flexShrink: 0 }}>
              {upiTerminal.razorpayOrder?.demoMode ? (
                <>
                  <button
                    className="btn btn-success btn-sm flex-grow-1 fw-semibold"
                    onClick={handleConfirmUpiTerminal}
                    disabled={isProcessing || !upiVerifiedChecked || utrNumber.trim().length < 6}
                  >
                    Verify &amp; Complete Payment
                  </button>
                  <button
                    className="btn btn-outline-danger btn-sm"
                    onClick={handleCancelUpiTerminal}
                    disabled={isProcessing}
                  >
                    Cancel
                  </button>
                </>
              ) : (
                <button
                  className="btn btn-outline-danger btn-sm w-100"
                  onClick={handleCancelUpiTerminal}
                  disabled={isProcessing}
                >
                  Cancel Order &amp; Restore Stock
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {showPopup && orderDetails && (
        <ReceiptPopup
          orderDetails={orderDetails}
          onClose={() => setShowPopup(false)}
          onPrint={handlePrintReceipt}
          onEmailReceipt={() => emailReceiptInBackground(orderDetails.orderId, orderDetails.customerEmail)}
          emailStatus={receiptEmailStatus}
        />
      )}
    </div>
  );
};

export default CardSummary;
