import { useContext, useEffect, useState } from "react";
import "./OrderHistory.css";
import { AppContext } from "../../context/AppContext";
import { latestOrder, refundOrder, summarizeOrders } from "../../service/OrderService";
import ReceiptPopup from "../../components/ReceiptPopup/ReceiptPopup";
import toast from "react-hot-toast";

const PAGE_SIZE = 10;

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
        const response = await latestOrder(0, PAGE_SIZE, searchValue, currentFilters);
        const fetchedOrders = response.data.content || [];
        setOrders(fetchedOrders);
        setPageNo(response.data.number || 0);
        setHasMoreOrders(hasNextPage(response.data, fetchedOrders.length));
      } catch (e) {
        console.error(e);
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

  const handleSummarize = async () => {
    try {
      setSummaryLoading(true);
      const response = await summarizeOrders(languageMeta?.aiName || "English");
      setSummary(response.data);
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to generate AI summary");
    } finally {
      setSummaryLoading(false);
    }
  };

  const handleRefund = async (orderId) => {
    const reason = window.prompt("Enter return/refund reason:", "Customer returned item");
    if (reason === null) return;
    try {
      const res = await refundOrder(orderId, reason);
      setOrders((prev) => prev.map((o) => (o.orderId === orderId ? res.data : o)));
      toast.success(`Order ${orderId} refunded & stock restored`);
    } catch (error) {
      toast.error(error.response?.data?.message || "Refund failed");
    }
  };

  const handleExportCsv = () => {
    if (orders.length === 0) return;
    const headers = ["OrderId", "Customer", "Phone", "Subtotal", "Discount", "Tax", "GrandTotal", "Payment", "Status", "Cashier", "CreatedAt"];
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
        <div className="d-flex gap-2">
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
          >
            <i className="bi bi-stars me-1"></i>
            {summaryLoading ? "Analyzing..." : "AI Business Summary"}
          </button>
        </div>
      </div>

      {/* Filters Toolbar */}
      <div className="row g-2 mb-3 align-items-center">
        <div className="col-lg-3 col-md-4">
          <input
            type="text"
            className="form-control form-control-sm"
            placeholder="Search order ID, customer, phone..."
            value={searchValue}
            onChange={(e) => setSearchValue(e.target.value)}
          />
        </div>
        <div className="col-lg-2 col-md-4">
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
        <div className="col-lg-2 col-md-4">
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
        <div className="col-lg-5 col-md-12">
          <div className="d-flex align-items-center gap-2 flex-wrap">
            <div className="input-group input-group-sm" style={{ flex: "1 1 150px" }}>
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
            <div className="input-group input-group-sm" style={{ flex: "1 1 150px" }}>
              <span className="input-group-text bg-dark text-light border-secondary">To</span>
              <input
                type="date"
                className="form-control form-control-sm"
                value={toDate}
                onChange={(e) => setToDate(e.target.value)}
                title="To Date"
              />
            </div>
            {(fromDate || toDate) && (
              <button
                type="button"
                className="btn btn-outline-warning btn-sm"
                onClick={() => {
                  setFromDate("");
                  setToDate("");
                }}
                title="Clear date filter"
              >
                Clear
              </button>
            )}
          </div>
        </div>
      </div>

      {loading && <div className="text-center py-4 text-light">Loading orders...</div>}
      {!loading && orders.length === 0 && (
        <div className="text-center py-4 text-light">No order found</div>
      )}

      {!loading && orders.length > 0 && (
        <>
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
                        {order.customerName}
                        <br />
                        <small className="text-secondary">{order.phoneNumber}</small>
                      </td>
                      <td className="small">{formatItems(order.items)}</td>
                      <td>
                        ₹{Number(order.grandTotal || 0).toFixed(2)}
                        {Number(order.discountAmount || 0) > 0 && (
                          <div className="small text-success">-₹{Number(order.discountAmount).toFixed(0)} off</div>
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
                      </td>
                      <td className="small">{formatDate(order.createdAt)}</td>
                      <td className="d-flex gap-1">
                        <button
                          className="btn btn-outline-warning btn-sm"
                          onClick={() => setSelectedReceipt(order)}
                          title="View / Print Receipt"
                        >
                          <i className="bi bi-receipt"></i>
                        </button>
                        {status === "COMPLETED" && (
                          <button
                            className="btn btn-outline-danger btn-sm"
                            onClick={() => handleRefund(order.orderId)}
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
                <span className="summary-label">Gemini AI Structured Insights</span>
                <h5>{summary.headline || "Business Analytics Summary"}</h5>
              </div>
              <button
                type="button"
                className="btn btn-sm btn-outline-light"
                onClick={() => setSummary(null)}
              >
                Close
              </button>
            </div>
            <div className="p-3">
              {Array.isArray(summary.highlights) && (
                <div className="mb-3">
                  <h6 className="fw-bold">Key Highlights</h6>
                  <ul className="mb-0">
                    {summary.highlights.map((h, i) => (
                      <li key={i}>{h}</li>
                    ))}
                  </ul>
                </div>
              )}
              {summary.topProductsInsight && (
                <p className="mb-2"><strong>Top Products:</strong> {summary.topProductsInsight}</p>
              )}
              {Array.isArray(summary.restockAlerts) && summary.restockAlerts.length > 0 && (
                <div className="mb-2">
                  <strong>Restock Alerts:</strong> {summary.restockAlerts.join(" • ")}
                </div>
              )}
              {Array.isArray(summary.growthRecommendations) && (
                <div>
                  <h6 className="fw-bold">Recommendations</h6>
                  <ul className="mb-0">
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
        />
      )}
    </div>
  );
};

export default OrderHistory;
