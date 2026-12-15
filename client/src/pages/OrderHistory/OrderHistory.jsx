import { useContext, useEffect, useState } from "react";
import "./OrderHistory.css";
import { AppContext } from "../../context/AppContext";
import { fetchGstReport, latestOrder, refundOrder, sendOrderReceipt, summarizeOrders } from "../../service/OrderService";
import { fetchCustomerLedger } from "../../service/CustomerService";
import ReceiptPopup from "../../components/ReceiptPopup/ReceiptPopup";
import ShiftDrawerModal from "../../components/ShiftDrawerModal/ShiftDrawerModal";
import { useViewportMode } from "../../util/useViewportMode";
import { formatInrExact } from "../../util/formatCurrency";
import toast from "react-hot-toast";

const PAGE_SIZE = 10;
const REFUND_REASONS = [
  "Customer returned item",
  "Damaged or defective item",
  "Wrong item billed",
  "Order cancelled",
];

const hasNextPage = (pageData, loadedOrdersCount) => {
  if (typeof pageData.last === "boolean") {
    return !pageData.last;
  }
  return loadedOrdersCount === PAGE_SIZE;
};

const OrderHistory = () => {
  const { languageMeta } = useContext(AppContext);
  const [orders, setOrders] = useState([]);
  const [loading, setLoading] = useState(false);
  const [fetchError, setFetchError] = useState("");
  const [loadingMore, setLoadingMore] = useState(false);
  const [pageNo, setPageNo] = useState(0);
  const [hasMoreOrders, setHasMoreOrders] = useState(false);
  const [searchValue, setSearchValue] = useState("");
  const [paymentFilter, setPaymentFilter] = useState("ALL");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [summary, setSummary] = useState(null);
  const [summaryLoading, setSummaryLoading] = useState(false);
  const [selectedReceipt, setSelectedReceipt] = useState(null);
  const [receiptEmailStatus, setReceiptEmailStatus] = useState("idle");
  const [refundTarget, setRefundTarget] = useState(null);
  const [refundReason, setRefundReason] = useState("Customer returned item");
  const [refundBusy, setRefundBusy] = useState(false);
  const [refundError, setRefundError] = useState("");
  const [customerLedger, setCustomerLedger] = useState(null);
  const [ledgerLoading, setLedgerLoading] = useState(false);
  const [gstModalOpen, setGstModalOpen] = useState(false);
  const [gstMonth, setGstMonth] = useState(() => new Date().toISOString().slice(0, 7));
  const [gstReport, setGstReport] = useState(null);
  const [gstLoading, setGstLoading] = useState(false);
  const [shiftModalOpen, setShiftModalOpen] = useState(false);
  const { isMobile } = useViewportMode();

  const handleEmailReceipt = async () => {
    if (!selectedReceipt?.orderId) return;
    setReceiptEmailStatus("sending");
    try {
      await sendOrderReceipt(selectedReceipt.orderId);
      setReceiptEmailStatus("sent");
      toast.success(`Receipt sent to ${selectedReceipt.customerEmail}`);
    } catch (error) {
      setReceiptEmailStatus("failed");
      toast.error(error.response?.data?.message || "Could not send the receipt email. Please try again.");
    }
  };

  const loadGstReport = async (targetMonth = gstMonth) => {
    setGstLoading(true);
    try {
      const res = await fetchGstReport({ month: targetMonth });
      setGstReport(res.data);
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not load GST report");
    } finally {
      setGstLoading(false);
    }
  };

  const openGstModal = () => {
    setGstModalOpen(true);
    loadGstReport(gstMonth);
  };

  const downloadGstCsv = () => {
    if (!gstReport) return;
    const lines = [
      "GST Slab Report (GSTR-1)",
      `Period,${gstReport.fromDate} to ${gstReport.toDate}`,
      `Completed Orders,${gstReport.completedOrders}`,
      "",
      "GST Rate %,Units,Taxable Value,CGST,SGST,Total Tax,Gross Sales",
      ...(gstReport.slabSummary || []).map((s) =>
        [s.gstRate, s.itemUnits, s.taxableValue, s.cgst, s.sgst, s.totalTax, s.grossSales].join(",")
      ),
      "",
      "HSN Summary",
      "HSN Code,GST Rate %,Quantity,Taxable Value,CGST,SGST,Total Tax",
      ...(gstReport.hsnSummary || []).map((h) =>
        [h.hsnCode, h.gstRate, h.quantity, h.taxableValue, h.cgst, h.sgst, h.totalTax].join(",")
      ),
    ];
    const blob = new Blob([lines.join("\n")], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `gstr1_summary_${gstMonth}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  };

  const openCustomerLedger = async (order) => {
    const phone = (order?.phoneNumber || "").trim();
    if (!phone) return;
    setLedgerLoading(true);
    setCustomerLedger({ name: order.customerName, phoneNumber: phone, customer: null, orders: [] });
    try {
      const res = await fetchCustomerLedger(phone);
      setCustomerLedger({
        name: res.data?.customer?.name || order.customerName,
        phoneNumber: phone,
        customer: res.data?.customer || null,
        orders: Array.isArray(res.data?.orders) ? res.data.orders : [],
      });
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not load customer history");
      setCustomerLedger(null);
    } finally {
      setLedgerLoading(false);
    }
  };

  const currentFilters = {
    paymentMethod: paymentFilter,
    status: statusFilter,
    fromDate,
    toDate,
  };

  useEffect(() => {
    const fetchOrders = async () => {
      try {
        setLoading(true);
        setFetchError("");
        const response = await latestOrder(0, PAGE_SIZE, searchValue, currentFilters);
        const fetchedOrders = response.data.content || [];
        setOrders(fetchedOrders);
        setPageNo(response.data.number || 0);
        setHasMoreOrders(hasNextPage(response.data, fetchedOrders.length));
      } catch (e) {
        console.error(e);
        const msg = e.response?.data?.message || "Unable to load orders. Check that the backend server is running.";
        setFetchError(msg);
        toast.error(msg);
      } finally {
        setLoading(false);
      }
    };
    fetchOrders();
  }, [searchValue, paymentFilter, statusFilter, fromDate, toDate]); // eslint-disable-line react-hooks/exhaustive-deps

  const handleViewMore = async () => {
    try {
      setLoadingMore(true);
      const nextPage = pageNo + 1;
      const response = await latestOrder(nextPage, PAGE_SIZE, searchValue, currentFilters);
      const nextOrders = response.data.content || [];
      setOrders((prev) => [...prev, ...nextOrders]);
      setPageNo(response.data.number ?? nextPage);
      setHasMoreOrders(hasNextPage(response.data, nextOrders.length));
    } catch (e) {
      console.error(e);
    } finally {
      setLoadingMore(false);
    }
  };

  const hasActiveFilters = Boolean(
    searchValue.trim()
      || paymentFilter !== "ALL"
      || statusFilter !== "ALL"
      || fromDate
      || toDate
  );

  const handleSummarize = async () => {
    try {
      setSummaryLoading(true);
      const response = await summarizeOrders(languageMeta?.aiName || "English", {
        searchValue,
        paymentMethod: paymentFilter,
        status: statusFilter,
        fromDate,
        toDate,
      });
      setSummary(response.data);
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to generate AI summary");
    } finally {
      setSummaryLoading(false);
    }
  };

  const now = new Date();
  const yyyy = now.getFullYear();
  const mm = String(now.getMonth() + 1).padStart(2, "0");
  const dd = String(now.getDate()).padStart(2, "0");
  const todayIso = `${yyyy}-${mm}-${dd}`;
  const monthStartIso = `${yyyy}-${mm}-01`;
  const isTodaySelected = fromDate === todayIso && toDate === todayIso;
  const isMonthSelected = fromDate === monthStartIso && toDate === todayIso;

  const applyTodayPreset = () => {
    setFromDate(todayIso);
    setToDate(todayIso);
  };

  const applyThisMonthPreset = () => {
    setFromDate(monthStartIso);
    setToDate(todayIso);
  };

  const clearAllFilters = () => {
    setSearchValue("");
    setPaymentFilter("ALL");
    setStatusFilter("ALL");
    setFromDate("");
    setToDate("");
  };

  const openRefundModal = (order) => {
    setRefundTarget(order);
    setRefundReason("Customer returned item");
    setRefundError("");
  };

  const closeRefundModal = () => {
    if (refundBusy) return;
    setRefundTarget(null);
    setRefundError("");
  };

  const handleConfirmRefund = async (e) => {
    e.preventDefault();
    if (!refundTarget || refundBusy) return;
    setRefundBusy(true);
    setRefundError("");
    try {
      const cleanReason = refundReason.trim() || "Customer returned item";
      const res = await refundOrder(refundTarget.orderId, cleanReason);
      setOrders((prev) => prev.map((o) => (o.orderId === refundTarget.orderId ? res.data : o)));
      toast.success(`Order ${refundTarget.orderId} refunded & stock restored`);
      setRefundTarget(null);
    } catch (error) {
      const msg = error.response?.data?.message || "Could not complete refund. Please try again.";
      setRefundError(msg);
      toast.error(msg);
    } finally {
      setRefundBusy(false);
    }
  };

  const handleExportCsv = () => {
    if (orders.length === 0) return;
    const headers = ["OrderId", "Customer", "Phone", "Subtotal", "Discount", "Tax", "GrandTotal", "Payment", "Status", "RefundReason", "Cashier", "CreatedAt"];
    const rows = orders.map((o) => [
      o.orderId,
      `"${(o.customerName || "").replaceAll('"', '""')}"`,
      o.phoneNumber || "",
      o.subtotal ?? 0,
      o.discountAmount ?? 0,
      o.tax ?? 0,
      o.grandTotal ?? 0,
      o.paymentMethod,
      o.paymentDetails?.status || "PENDING",
      `"${(o.paymentDetails?.refundReason || "").replaceAll('"', '""')}"`,
      o.cashierEmail || "",
      o.createdAt,
    ]);
    const csv = [headers.join(","), ...rows.map((r) => r.join(","))].join("\n");
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `orders_export_${new Date().toISOString().slice(0, 10)}.csv`;
    link.click();
    URL.revokeObjectURL(url);
  };

  const formatItems = (items = []) => {
    return items.map((item) => `${item.name} × ${item.quantity}`).join(", ");
  };

  const formatDate = (dateString) => {
    return new Date(dateString).toLocaleDateString("en-US", {
      year: "numeric",
      month: "short",
      day: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    });
  };

  return (
    <div className="orders-history-container">
      <div className="d-flex flex-wrap justify-content-between align-items-center mb-3 gap-2">
        <h2 className="mb-0 text-light">All Orders</h2>
        <div className="d-flex flex-wrap gap-2">
          <button
            className="btn btn-outline-warning btn-sm"
            onClick={() => setShiftModalOpen(true)}
          >
            <i className="bi bi-cash-coin me-1"></i>Shift Z-Reports
          </button>
          <button
            className="btn btn-outline-info btn-sm"
            onClick={openGstModal}
          >
            <i className="bi bi-file-earmark-spreadsheet me-1"></i>GSTR-1 Report
          </button>
          <button
            className="btn btn-outline-success btn-sm"
            onClick={handleExportCsv}
            disabled={orders.length === 0}
          >
            <i className="bi bi-file-earmark-arrow-down me-1"></i>Export CSV
          </button>
          <button
            className="btn btn-primary btn-sm"
            onClick={handleSummarize}
            disabled={summaryLoading || loading}
            title={hasActiveFilters ? "Analyze currently filtered orders" : "Analyze overall store orders"}
          >
            <i className="bi bi-stars me-1"></i>
            {summaryLoading
              ? "Analyzing..."
              : hasActiveFilters
                ? "AI Summary (Filtered)"
                : "AI Business Summary"}
          </button>
        </div>
      </div>

      {/* Filters Toolbar */}
      <div className="orders-filter-bar mb-3">
        <div className="row g-2 mb-2">
          <div className="col-md-6 col-lg-5">
            <input
              type="text"
              className="form-control form-control-sm"
              placeholder="Search order ID, customer, phone..."
              value={searchValue}
              onChange={(e) => setSearchValue(e.target.value)}
            />
          </div>
          <div className="col-sm-6 col-md-3 col-lg-3">
            <select
              className="form-select form-select-sm"
              value={paymentFilter}
              onChange={(e) => setPaymentFilter(e.target.value)}
            >
              <option value="ALL">All Payments</option>
              <option value="CASH">Cash</option>
              <option value="UPI">UPI</option>
              <option value="SPLIT">Split</option>
            </select>
          </div>
          <div className="col-sm-6 col-md-3 col-lg-4">
            <select
              className="form-select form-select-sm"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
            >
              <option value="ALL">All Status</option>
              <option value="COMPLETED">Completed</option>
              <option value="PENDING">Pending</option>
              <option value="REFUNDED">Refunded</option>
              <option value="FAILED">Failed</option>
            </select>
          </div>
        </div>
        <div className="row g-2 align-items-center">
          <div className="col-lg-7 col-xl-6">
            <div className="d-flex align-items-center gap-2 flex-wrap flex-sm-nowrap">
              <div className="input-group input-group-sm flex-grow-1">
                <span className="input-group-text bg-dark text-light border-secondary">From</span>
                <input
                  type="date"
                  className="form-control form-control-sm"
                  value={fromDate}
                  onChange={(e) => setFromDate(e.target.value)}
                  title="From Date"
                />
              </div>
              <span className="small text-light text-opacity-75 fw-semibold">to</span>
              <div className="input-group input-group-sm flex-grow-1">
                <span className="input-group-text bg-dark text-light border-secondary">To</span>
                <input
                  type="date"
                  className="form-control form-control-sm"
                  value={toDate}
                  onChange={(e) => setToDate(e.target.value)}
                  title="To Date"
                />
              </div>
            </div>
          </div>
          <div className="col-lg-5 col-xl-6 d-flex align-items-center justify-content-between gap-2 flex-wrap">
            <div className="d-flex align-items-center gap-2 flex-wrap">
              <div className="btn-group btn-group-sm" role="group" aria-label="Quick date filters">
                <button
                  type="button"
                  className={`btn ${isTodaySelected ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
                  onClick={applyTodayPreset}
                  title="Filter Today's orders"
                >
                  Today
                </button>
                <button
                  type="button"
                  className={`btn ${isMonthSelected ? "btn-info text-dark fw-semibold" : "btn-outline-info"}`}
                  onClick={applyThisMonthPreset}
                  title="Filter This Month's orders"
                >
                  This Month
                </button>
              </div>
              {hasActiveFilters && (
                <button
                  type="button"
                  className="btn btn-outline-warning btn-sm"
                  onClick={clearAllFilters}
                  title="Clear all filters"
                >
                  <i className="bi bi-x-circle me-1"></i>Clear
                </button>
              )}
            </div>
            {!loading && (
              <span className="small text-light text-opacity-75 ms-auto">
                {orders.length} {orders.length === 1 ? "order" : "orders"} loaded
              </span>
            )}
          </div>
        </div>
      </div>

      {loading && <div className="text-center py-4 text-light">Loading orders...</div>}
      {!loading && fetchError && (
        <div className="alert alert-danger d-flex justify-content-between align-items-center my-3">
          <span>
            <i className="bi bi-exclamation-triangle-fill me-2"></i>
            {fetchError}
          </span>
          <button
            type="button"
            className="btn btn-outline-light btn-sm"
            onClick={() => window.location.reload()}
          >
            Retry
          </button>
        </div>
      )}
      {!loading && !fetchError && orders.length === 0 && (
        <div className="card bg-dark border-secondary text-center p-5 my-3">
          <i className="bi bi-receipt-cutoff text-warning fs-1 mb-2"></i>
          <h5 className="text-light mb-1">
            {hasActiveFilters ? "No orders match these filters" : "No orders recorded yet"}
          </h5>
          <p className="text-secondary small mb-3">
            {hasActiveFilters
              ? "Try widening your date range or clearing the search/payment filters."
              : "Completed and pending bills from POS Billing will appear here."}
          </p>
          {hasActiveFilters && (
            <div>
              <button
                type="button"
                className="btn btn-outline-warning btn-sm"
                onClick={() => {
                  setSearchValue("");
                  setPaymentFilter("ALL");
                  setStatusFilter("ALL");
                  setFromDate("");
                  setToDate("");
                }}
              >
                <i className="bi bi-arrow-counterclockwise me-1"></i>Reset Filters
              </button>
            </div>
          )}
        </div>
      )}

      {!loading && orders.length > 0 && (
        <>
          {isMobile ? (
            <div className="order-mobile-cards">
              {orders.map((order) => {
                const status = order.paymentDetails?.status || "PENDING";
                return (
                  <article key={order.orderId} className="order-mobile-card">
                    <div className="order-mobile-card-top">
                      <div>
                        <div className="small text-secondary">{order.orderId}</div>
                        {order.phoneNumber ? (
                          <button
                            type="button"
                            className="btn btn-link p-0 text-start text-info text-decoration-none fw-semibold"
                            onClick={() => openCustomerLedger(order)}
                          >
                            {order.customerName} <small className="text-secondary">({order.phoneNumber})</small>
                          </button>
                        ) : (
                          <div className="fw-semibold text-light">{order.customerName}</div>
                        )}
                      </div>
                      <span
                        className={`badge ${
                          status === "COMPLETED"
                            ? "bg-success"
                            : status === "REFUNDED"
                            ? "bg-secondary"
                            : status === "FAILED"
                            ? "bg-danger"
                            : "bg-warning text-dark"
                        }`}
                      >
                        {status}
                      </span>
                    </div>
                    <div className="small text-light text-opacity-75">{formatItems(order.items)}</div>
                    <div className="order-mobile-card-meta">
                      <strong className="text-warning">{formatInrExact(order.grandTotal)}</strong>
                      <span>{order.paymentMethod} · {formatDate(order.createdAt)}</span>
                    </div>
                    <div className="order-mobile-card-actions">
                      <button
                        className="btn btn-outline-warning btn-sm"
                        onClick={() => {
                          setReceiptEmailStatus("idle");
                          setSelectedReceipt(order);
                        }}
                      >
                        <i className="bi bi-receipt me-1"></i>Receipt
                      </button>
                      {status === "COMPLETED" && (
                        <button
                          className="btn btn-outline-danger btn-sm"
                          onClick={() => openRefundModal(order)}
                        >
                          Refund
                        </button>
                      )}
                    </div>
                  </article>
                );
              })}
            </div>
          ) : (
          <div className="table-responsive">
            <table className="table table-dark table-striped table-hover align-middle">
              <thead>
                <tr>
                  <th>Order Id</th>
                  <th>Customer</th>
                  <th>Items</th>
                  <th>Total</th>
                  <th>Payment</th>
                  <th>Status</th>
                  <th>Date</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {orders.map((order) => {
                  const status = order.paymentDetails?.status || "PENDING";
                  return (
                    <tr key={order.orderId}>
                      <td className="small">{order.orderId}</td>
                      <td>
                        {order.phoneNumber ? (
                          <button
                            type="button"
                            className="btn btn-link p-0 text-start text-info text-decoration-none fw-semibold"
                            onClick={() => openCustomerLedger(order)}
                            title="View customer purchase history & loyalty ledger"
                          >
                            {order.customerName}
                            <br />
                            <small className="text-secondary">{order.phoneNumber}</small>
                          </button>
                        ) : (
                          <>
                            {order.customerName}
                            <br />
                            <small className="text-secondary">{order.phoneNumber}</small>
                          </>
                        )}
                      </td>
                      <td className="small">{formatItems(order.items)}</td>
                      <td>
                        {formatInrExact(order.grandTotal)}
                        {Number(order.discountAmount || 0) > 0 && (
                          <div className="small text-success">
                            -{formatInrExact(order.discountAmount, 0)} off
                          </div>
                        )}
                      </td>
                      <td>{order.paymentMethod}</td>
                      <td>
                        <span
                          className={`badge ${
                            status === "COMPLETED"
                              ? "bg-success"
                              : status === "REFUNDED"
                              ? "bg-secondary"
                              : status === "FAILED"
                              ? "bg-danger"
                              : "bg-warning text-dark"
                          }`}
                        >
                          {status}
                        </span>
                        {status === "REFUNDED" && (
                          <div
                            className="small text-warning mt-1"
                            style={{ maxWidth: 210, whiteSpace: "normal", lineHeight: 1.3 }}
                            title={
                              order.paymentDetails?.refundedAt
                                ? `Refunded on ${formatDate(order.paymentDetails.refundedAt)}`
                                : undefined
                            }
                          >
                            {order.paymentDetails?.refundReason || "Customer return"}
                          </div>
                        )}
                      </td>
                      <td className="small">{formatDate(order.createdAt)}</td>
                      <td className="d-flex gap-1">
                        <button
                          className="btn btn-outline-warning btn-sm"
                          onClick={() => {
                            setReceiptEmailStatus("idle");
                            setSelectedReceipt(order);
                          }}
                          title="View / Print Receipt"
                        >
                          <i className="bi bi-receipt"></i>
                        </button>
                        {status === "COMPLETED" && (
                          <button
                            className="btn btn-outline-danger btn-sm"
                            onClick={() => openRefundModal(order)}
                            title="Refund & Restore Stock"
                          >
                            Refund
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          )}

          {hasMoreOrders && (
            <div className="d-flex justify-content-center mt-3">
              <button
                className="btn btn-outline-light view-more-orders-btn"
                onClick={handleViewMore}
                disabled={loadingMore}
              >
                {loadingMore ? "Loading..." : "View More"}
              </button>
            </div>
          )}
        </>
      )}

      {summary && (
        <section className="summary-wrapper mt-4" aria-label="Order summary">
          <div className="summary-card shadow">
            <div className="summary-header">
              <div>
                <div className="d-flex flex-wrap align-items-center gap-2 mb-1">
                  <span className="summary-label mb-0">
                    <i className="bi bi-stars me-1"></i>Store Business Insights
                  </span>
                  {summary.periodLabel && (
                    <span className={`badge ${summary.filtered ? "bg-info text-dark" : "bg-secondary text-light"}`}>
                      {summary.periodLabel}
                    </span>
                  )}
                </div>
                <h5>{summary.headline || "Store Business Summary"}</h5>
              </div>
              <button
                type="button"
                className="btn btn-sm btn-outline-light"
                onClick={() => setSummary(null)}
              >
                Close
              </button>
            </div>
            <div className="summary-body">
              {Array.isArray(summary.highlights) && (
                <div className="summary-section">
                  <h6>Key Highlights</h6>
                  <ul>
                    {summary.highlights.map((h, i) => (
                      <li key={i}>{h}</li>
                    ))}
                  </ul>
                </div>
              )}
              {(summary.topProductsInsight || (Array.isArray(summary.restockAlerts) && summary.restockAlerts.length > 0)) && (
                <div className="row g-2">
                  {summary.topProductsInsight && (
                    <div className="col-md-6">
                      <div className="summary-section h-100">
                        <h6>Best-Selling Products</h6>
                        <p className="mb-0 small text-light">{summary.topProductsInsight}</p>
                      </div>
                    </div>
                  )}
                  {Array.isArray(summary.restockAlerts) && summary.restockAlerts.length > 0 && (
                    <div className="col-md-6">
                      <div className="summary-section h-100">
                        <h6>Stock Alerts</h6>
                        <p className="mb-0 small text-light">{summary.restockAlerts.join(" • ")}</p>
                      </div>
                    </div>
                  )}
                </div>
              )}
              {Array.isArray(summary.growthRecommendations) && (
                <div className="summary-section">
                  <h6>Recommendations</h6>
                  <ul>
                    {summary.growthRecommendations.map((r, i) => (
                      <li key={i}>{r}</li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          </div>
        </section>
      )}

      {selectedReceipt && (
        <ReceiptPopup
          orderDetails={selectedReceipt}
          onClose={() => setSelectedReceipt(null)}
          onPrint={() => window.print()}
          onEmailReceipt={handleEmailReceipt}
          emailStatus={receiptEmailStatus}
        />
      )}

      {refundTarget && (
        <div
          className="refund-modal-backdrop"
          onMouseDown={(event) => event.target === event.currentTarget && closeRefundModal()}
        >
          <section
            className="refund-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="refund-modal-title"
          >
            <div className="d-flex align-items-start justify-content-between gap-3 mb-3">
              <div className="d-flex align-items-center gap-3">
                <div className="refund-modal-icon">
                  <i className="bi bi-arrow-counterclockwise" aria-hidden="true"></i>
                </div>
                <div>
                  <h5 id="refund-modal-title" className="mb-0 text-white fw-bold">
                    Refund Order &amp; Restore Stock
                  </h5>
                  <div className="small text-light text-opacity-75">
                    {refundTarget.orderId} • {refundTarget.customerName}
                  </div>
                </div>
              </div>
              <button
                type="button"
                className="btn-close btn-close-white btn-sm"
                onClick={closeRefundModal}
                disabled={refundBusy}
                aria-label="Close refund dialog"
              ></button>
            </div>

            <div className="refund-summary-strip mb-3">
              <div>
                <div className="small text-secondary">Refund Amount</div>
                <div className="fw-bold text-warning fs-5">
                  {formatInrExact(refundTarget.grandTotal)}
                </div>
              </div>
              <div className="text-end">
                <div className="small text-secondary">Payment Mode</div>
                <div className="fw-semibold text-light">{refundTarget.paymentMethod}</div>
              </div>
            </div>

            <form onSubmit={handleConfirmRefund}>
              <div className="mb-2">
                <label className="form-label small fw-semibold text-light mb-1">
                  Quick Reason
                </label>
                <div className="d-flex flex-wrap gap-1 mb-2">
                  {REFUND_REASONS.map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      className={`btn btn-sm py-0 px-2 ${
                        refundReason === preset ? "btn-warning text-dark fw-semibold" : "btn-outline-secondary text-light"
                      }`}
                      onClick={() => setRefundReason(preset)}
                      disabled={refundBusy}
                    >
                      {preset}
                    </button>
                  ))}
                </div>
              </div>

              <div className="mb-3">
                <label htmlFor="refund-reason-input" className="form-label small fw-semibold text-light">
                  Return / Refund Reason
                </label>
                <input
                  id="refund-reason-input"
                  type="text"
                  className="form-control bg-dark text-light border-secondary"
                  value={refundReason}
                  onChange={(e) => setRefundReason(e.target.value)}
                  maxLength={200}
                  required
                  disabled={refundBusy}
                />
              </div>

              {refundError && (
                <div className="alert alert-danger py-2 px-3 small mb-3">
                  <i className="bi bi-exclamation-triangle-fill me-2"></i>
                  {refundError}
                </div>
              )}

              <div className="d-flex justify-content-end gap-2">
                <button
                  type="button"
                  className="btn btn-outline-secondary"
                  onClick={closeRefundModal}
                  disabled={refundBusy}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="btn btn-danger fw-semibold"
                  disabled={refundBusy}
                >
                  {refundBusy ? "Processing Refund..." : "Confirm Refund & Restore Stock"}
                </button>
              </div>
            </form>
          </section>
        </div>
      )}

      {customerLedger && (
        <div
          className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
          style={{ backgroundColor: "rgba(0, 0, 0, 0.72)", zIndex: 1060 }}
          onClick={() => setCustomerLedger(null)}
        >
          <section
            className="card bg-dark text-light border border-secondary rounded-4 shadow-lg w-100"
            style={{ maxWidth: "640px", maxHeight: "85vh" }}
            role="dialog"
            aria-modal="true"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="card-body p-4 d-flex flex-column" style={{ maxHeight: "85vh" }}>
              <div className="d-flex justify-content-between align-items-start gap-2 mb-3">
                <div>
                  <h5 className="mb-1 fw-bold text-warning">
                    <i className="bi bi-person-vcard me-2"></i>
                    {customerLedger.name || "Customer Ledger"}
                  </h5>
                  <div className="small text-secondary">{customerLedger.phoneNumber}</div>
                </div>
                <button
                  type="button"
                  className="btn-close btn-close-white"
                  aria-label="Close"
                  onClick={() => setCustomerLedger(null)}
                />
              </div>

              {customerLedger.customer && (
                <div className="row g-2 mb-3">
                  <div className="col-4">
                    <div className="bg-secondary bg-opacity-10 border border-secondary rounded-3 p-2 text-center">
                      <div className="small text-secondary">Loyalty Points</div>
                      <div className="fw-bold text-info fs-5">{customerLedger.customer.loyaltyPoints ?? 0}</div>
                    </div>
                  </div>
                  <div className="col-4">
                    <div className="bg-secondary bg-opacity-10 border border-secondary rounded-3 p-2 text-center">
                      <div className="small text-secondary">Visits</div>
                      <div className="fw-bold text-light fs-5">{customerLedger.customer.visitCount ?? customerLedger.orders.length}</div>
                    </div>
                  </div>
                  <div className="col-4">
                    <div className="bg-secondary bg-opacity-10 border border-secondary rounded-3 p-2 text-center">
                      <div className="small text-secondary">Total Spent</div>
                      <div className="fw-bold text-warning fs-5">
                        {formatInrExact(customerLedger.customer.totalSpent ?? 0, 0)}
                      </div>
                    </div>
                  </div>
                </div>
              )}

              <div className="overflow-y-auto flex-grow-1 pe-1">
                {ledgerLoading ? (
                  <div className="text-center py-4 text-secondary">Loading customer bills...</div>
                ) : customerLedger.orders.length === 0 ? (
                  <div className="text-center py-4 text-secondary">No past orders found for this phone number.</div>
                ) : (
                  <div className="d-flex flex-column gap-2">
                    {customerLedger.orders.map((ord) => {
                      const st = ord.paymentDetails?.status || "PENDING";
                      return (
                        <div
                          key={ord.orderId}
                          className="p-3 bg-secondary bg-opacity-10 border border-secondary rounded-3 d-flex flex-wrap justify-content-between align-items-center gap-2"
                        >
                          <div>
                            <div className="fw-semibold text-light small">{ord.orderId}</div>
                            <div className="text-secondary" style={{ fontSize: "0.75rem" }}>
                              {formatDate(ord.createdAt)} • {ord.paymentMethod} • {formatItems(ord.items)}
                            </div>
                            <div className="mt-1 d-flex gap-2 align-items-center" style={{ fontSize: "0.75rem" }}>
                              <span className={`badge ${st === "COMPLETED" ? "bg-success" : st === "REFUNDED" ? "bg-secondary" : "bg-warning text-dark"}`}>
                                {st}
                              </span>
                              {Number(ord.loyaltyPointsEarned) > 0 && (
                                <span className="text-info">+{ord.loyaltyPointsEarned} pts</span>
                              )}
                              {Number(ord.loyaltyPointsRedeemed) > 0 && (
                                <span className="text-warning">-{ord.loyaltyPointsRedeemed} redeemed</span>
                              )}
                            </div>
                          </div>
                          <div className="text-end">
                            <div className="fw-bold text-warning">{formatInrExact(ord.grandTotal)}</div>
                            <button
                              type="button"
                              className="btn btn-outline-warning btn-sm mt-1"
                              onClick={() => {
                                setCustomerLedger(null);
                                setReceiptEmailStatus("idle");
                                setSelectedReceipt(ord);
                              }}
                            >
                              <i className="bi bi-receipt me-1"></i>Receipt
                            </button>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>
          </section>
        </div>
      )}

      {gstModalOpen && (
        <div
          className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
          style={{ backgroundColor: "rgba(0, 0, 0, 0.75)", zIndex: 1065 }}
          onClick={() => setGstModalOpen(false)}
        >
          <section
            className="card bg-dark text-light border border-info rounded-4 shadow-lg w-100"
            style={{ maxWidth: "740px", maxHeight: "88vh" }}
            role="dialog"
            aria-modal="true"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="card-body p-4 d-flex flex-column" style={{ maxHeight: "88vh" }}>
              <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
                <h5 className="mb-0 text-info fw-bold">
                  <i className="bi bi-file-earmark-spreadsheet me-2"></i>GSTR-1 Tax Slab & HSN Summary
                </h5>
                <div className="d-flex align-items-center gap-2">
                  <input
                    type="month"
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    value={gstMonth}
                    onChange={(e) => {
                      setGstMonth(e.target.value);
                      loadGstReport(e.target.value);
                    }}
                  />
                  <button
                    type="button"
                    className="btn btn-outline-success btn-sm text-nowrap"
                    onClick={downloadGstCsv}
                    disabled={!gstReport || gstLoading}
                  >
                    <i className="bi bi-download me-1"></i>CSV
                  </button>
                  <button
                    type="button"
                    className="btn-close btn-close-white"
                    aria-label="Close"
                    onClick={() => setGstModalOpen(false)}
                  />
                </div>
              </div>

              <div className="overflow-y-auto flex-grow-1 pe-1">
                {gstLoading ? (
                  <div className="text-center py-4 text-secondary">Calculating GST slabs...</div>
                ) : !gstReport ? null : (
                  <>
                    <div className="row g-2 mb-3">
                      <div className="col-6 col-md-3">
                        <div className="p-2 rounded-3 bg-secondary bg-opacity-10 border border-secondary">
                          <div className="text-secondary" style={{ fontSize: "0.72rem" }}>Completed Bills</div>
                          <div className="fw-bold text-light">{gstReport.completedOrders}</div>
                        </div>
                      </div>
                      <div className="col-6 col-md-3">
                        <div className="p-2 rounded-3 bg-secondary bg-opacity-10 border border-secondary">
                          <div className="text-secondary" style={{ fontSize: "0.72rem" }}>Taxable Value</div>
                          <div className="fw-bold text-light">{formatInrExact(gstReport.totals?.taxableValue)}</div>
                        </div>
                      </div>
                      <div className="col-6 col-md-3">
                        <div className="p-2 rounded-3 bg-secondary bg-opacity-10 border border-secondary">
                          <div className="text-secondary" style={{ fontSize: "0.72rem" }}>CGST + SGST</div>
                          <div className="fw-bold text-info">
                            {formatInrExact(gstReport.totals?.cgst)} + {formatInrExact(gstReport.totals?.sgst)}
                          </div>
                        </div>
                      </div>
                      <div className="col-6 col-md-3">
                        <div className="p-2 rounded-3 bg-warning bg-opacity-10 border border-warning">
                          <div className="text-warning" style={{ fontSize: "0.72rem" }}>Gross Sales</div>
                          <div className="fw-bold text-warning">{formatInrExact(gstReport.totals?.grossSales)}</div>
                        </div>
                      </div>
                    </div>

                    <h6 className="text-warning small fw-bold mb-2">Tax Slab Breakdown</h6>
                    <div className="table-responsive mb-3">
                      <table className="table table-dark table-sm align-middle mb-0">
                        <thead>
                          <tr>
                            <th>GST %</th>
                            <th>Units</th>
                            <th>Taxable</th>
                            <th>CGST</th>
                            <th>SGST</th>
                            <th>Total Tax</th>
                            <th>Gross</th>
                          </tr>
                        </thead>
                        <tbody>
                          {(gstReport.slabSummary || []).length === 0 ? (
                            <tr><td colSpan="7" className="text-center text-secondary py-3">No completed bills in this month.</td></tr>
                          ) : (
                            gstReport.slabSummary.map((row) => (
                              <tr key={row.gstRate}>
                                <td>{row.gstRate}%</td>
                                <td>{row.itemUnits}</td>
                                <td>{formatInrExact(row.taxableValue)}</td>
                                <td>{formatInrExact(row.cgst)}</td>
                                <td>{formatInrExact(row.sgst)}</td>
                                <td>{formatInrExact(row.totalTax)}</td>
                                <td className="fw-semibold text-warning">{formatInrExact(row.grossSales)}</td>
                              </tr>
                            ))
                          )}
                        </tbody>
                      </table>
                    </div>

                    <h6 className="text-info small fw-bold mb-2">HSN Summary</h6>
                    <div className="table-responsive">
                      <table className="table table-dark table-sm align-middle mb-0">
                        <thead>
                          <tr>
                            <th>HSN / SAC</th>
                            <th>GST %</th>
                            <th>Qty</th>
                            <th>Taxable</th>
                            <th>CGST</th>
                            <th>SGST</th>
                            <th>Total Tax</th>
                          </tr>
                        </thead>
                        <tbody>
                          {(gstReport.hsnSummary || []).length === 0 ? (
                            <tr><td colSpan="7" className="text-center text-secondary py-3">No HSN rows for this period.</td></tr>
                          ) : (
                            gstReport.hsnSummary.map((row, idx) => (
                              <tr key={`${row.hsnCode}-${row.gstRate}-${idx}`}>
                                <td>{row.hsnCode}</td>
                                <td>{row.gstRate}%</td>
                                <td>{row.quantity}</td>
                                <td>{formatInrExact(row.taxableValue)}</td>
                                <td>{formatInrExact(row.cgst)}</td>
                                <td>{formatInrExact(row.sgst)}</td>
                                <td>{formatInrExact(row.totalTax)}</td>
                              </tr>
                            ))
                          )}
                        </tbody>
                      </table>
                    </div>
                  </>
                )}
              </div>
            </div>
          </section>
        </div>
      )}

      <ShiftDrawerModal
        open={shiftModalOpen}
        initialTab="history"
        onClose={() => setShiftModalOpen(false)}
      />
    </div>
  );
};

export default OrderHistory;
