import { useContext, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import "./Dashboard.css";
import { AppContext } from "../../context/AppContext";
import { assets } from "../../assets/assets";
import { getShopTypeLabel } from "../../util/shopTypes";
import { formatInrChartLabel, formatInrCompact, formatInrExact } from "../../util/formatCurrency";
import { fetchDashboardData } from "../../service/Dashboard";
import {
  fetchAiStatus,
  fetchDemandForecast,
  generateRestockPlan,
} from "../../service/AiService";
import ActualVsPredictedChart from "../../components/ActualVsPredictedChart/ActualVsPredictedChart";
import AiChatbot from "../../components/AiChatbot/AiChatbot";
import toast from "react-hot-toast";

const Dashboard = () => {
  const { storeSettings, languageMeta, t } = useContext(AppContext);
  const aiLang = languageMeta?.aiName || "English";

  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [aiConfigured, setAiConfigured] = useState(false);
  const [restockPlan, setRestockPlan] = useState(null);
  const [restockLoading, setRestockLoading] = useState(false);
  const [salesView, setSalesView] = useState("days");
  const [selectedYear, setSelectedYear] = useState(new Date().getFullYear());
  const [mlForecast, setMlForecast] = useState(null);

  const handleYearChange = async (yr) => {
    const numYear = Number(yr);
    setSelectedYear(numYear);
    try {
      const dashRes = await fetchDashboardData(numYear);
      setData(dashRes.data);
    } catch {
      toast.error("Failed to load sales for " + numYear);
    }
  };

  useEffect(() => {
    const loadCore = async () => {
      try {
        const [dashRes, aiRes, fcRes] = await Promise.allSettled([
          fetchDashboardData(),
          fetchAiStatus(),
          fetchDemandForecast(false, aiLang),
        ]);
        if (dashRes.status === "fulfilled") {
          setData(dashRes.value.data);
        } else {
          toast.error("Unable to load dashboard data");
        }
        if (aiRes.status === "fulfilled") {
          setAiConfigured(Boolean(aiRes.value.data?.configured));
        }
        if (fcRes.status === "fulfilled") {
          setMlForecast(fcRes.value.data);
        }
      } catch (error) {
        console.error(error);
        toast.error("Unable to view dashboard data");
      } finally {
        setLoading(false);
      }
    };

    loadCore();
  }, [aiLang]);

  const handleGenerateRestock = async () => {
    setRestockLoading(true);
    try {
      const res = await generateRestockPlan(aiLang);
      setRestockPlan(res.data);
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to generate AI restock plan");
    } finally {
      setRestockLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="dashboard-wrapper">
        <div className="dashboard-container placeholder-glow">
          <div className="card bg-dark border-secondary p-4 mb-4 rounded-4">
            <span className="placeholder col-4 mb-2 rounded"></span>
            <span className="placeholder col-6 rounded"></span>
          </div>
          <div className="row g-3 mb-4">
            {[1, 2, 3, 4].map((idx) => (
              <div key={idx} className="col-md-6 col-xl-3">
                <div className="card bg-dark border-secondary p-3 rounded-4">
                  <span className="placeholder col-6 mb-2 rounded"></span>
                  <span className="placeholder col-8 py-2 rounded"></span>
                </div>
              </div>
            ))}
          </div>
          <div className="card bg-dark border-secondary p-4 rounded-4" style={{ height: "220px" }}>
            <span className="placeholder col-3 mb-3 rounded"></span>
            <span className="placeholder col-12 h-75 rounded"></span>
          </div>
        </div>
      </div>
    );
  }

  if (!data) {
    return <div className="dashboard-error">Failed to load the dashboard data...</div>;
  }

  const salesLast7Days = data.salesLast7Days || [];
  const monthlySales = data.monthlySales || [];
  const yearlySales = data.yearlySales || [];
  const availableYears = data.availableYears || [selectedYear];

  const activeBars =
    salesView === "months"
      ? monthlySales.map((m) => ({
          key: m.periodKey,
          label: m.label,
          revenue: m.revenue || 0,
          orderCount: m.orderCount || 0,
          tooltip: `${m.label} ${data.selectedYear || selectedYear}: ${formatInrExact(m.revenue, 0)} (${m.orderCount || 0} orders)`,
        }))
      : salesView === "years"
      ? yearlySales.map((y) => ({
          key: y.periodKey,
          label: y.label,
          revenue: y.revenue || 0,
          orderCount: y.orderCount || 0,
          tooltip: `Year ${y.label}: ${formatInrExact(y.revenue, 0)} (${y.orderCount || 0} orders)`,
        }))
      : salesLast7Days.map((d) => ({
          key: d.date,
          label: d.date.slice(5),
          revenue: d.revenue || 0,
          orderCount: d.orderCount || 0,
          tooltip: `${d.date}: ${formatInrExact(d.revenue, 0)} (${d.orderCount || 0} orders)`,
        }));

  const maxBarSales = Math.max(1, ...activeBars.map((b) => b.revenue || 0));
  const periodRevenue = activeBars.reduce((sum, b) => sum + (b.revenue || 0), 0);
  const periodOrders = activeBars.reduce((sum, b) => sum + (b.orderCount || 0), 0);

  const paymentBreakdown = data.paymentBreakdown || {};
  const totalPaymentVol = Math.max(
    1,
    Object.values(paymentBreakdown).reduce((sum, v) => sum + (v || 0), 0)
  );

  return (
    <div className="dashboard-wrapper">
      <div className="dashboard-container">
        {/* Executive Hero Header */}
        <div className="dash-hero d-flex flex-wrap justify-content-between align-items-center gap-3">
          <div className="d-flex align-items-center gap-3">
            <img
              src={storeSettings?.logoUrl || assets.logo}
              alt={storeSettings?.shopName || "Shop Logo"}
              width={52}
              height={52}
              className="rounded-3 object-fit-cover border border-warning border-opacity-50"
              onError={(e) => {
                e.currentTarget.src = assets.logo;
              }}
            />
            <div>
              <div className="d-flex align-items-center gap-2 flex-wrap">
                <h4 className="mb-0 fw-bold text-white">
                  {storeSettings?.shopName || "HisabKitab Store"}
                </h4>
                <span className="badge bg-success bg-opacity-75 text-white small">
                  ● Store Live
                </span>
                {storeSettings?.shopType && (
                  <span className="badge bg-dark border border-secondary text-info small">
                    {getShopTypeLabel(storeSettings.shopType)}
                  </span>
                )}
              </div>
              <div className="small text-light text-opacity-75 mt-1">
                {storeSettings?.tagline || t("dash_subtitle")} •{" "}
                {new Date().toLocaleDateString(undefined, { weekday: "short", day: "numeric", month: "short", year: "numeric" })}
              </div>
            </div>
          </div>

          <div className="d-flex flex-wrap align-items-center gap-2">
            <span className="badge bg-dark border border-info text-info px-3 py-2">
              🌐 {languageMeta?.nativeLabel || "English"}
            </span>
            <Link to="/explore" className="btn btn-warning btn-sm fw-semibold px-3 py-2">
              <i className="bi bi-cart-plus me-1"></i>
              {t("dash_new_bill")}
            </Link>
          </div>
        </div>

        {/* Quick daily overview */}
        <div className="stats-grid">
          <div className="stat-card">
            <div className="stat-icon"><i className="bi bi-currency-rupee"></i></div>
            <div className="stat-content">
              <h3>{t("dash_today_sales")}</h3>
              <p title={formatInrExact(data.todaySales)}>{formatInrCompact(data.todaySales)}</p>
              <div className="small text-light text-opacity-75">
                {data.todayOrderCount ?? 0} completed bill{data.todayOrderCount === 1 ? "" : "s"}
              </div>
            </div>
          </div>

          <div className="stat-card accent-blue">
            <div className="stat-icon blue-icon"><i className="bi bi-box-seam"></i></div>
            <div className="stat-content">
              <h3>Total Products</h3>
              <p>{data.totalActiveItems ?? 0}</p>
              <div className="small text-light text-opacity-75">Active in your catalog</div>
            </div>
          </div>

          <div className="stat-card accent-gold">
            <div className="stat-icon gold-icon"><i className="bi bi-cart-check"></i></div>
            <div className="stat-content">
              <h3>Items Sold Today</h3>
              <p>{data.todayUnitsSold ?? 0}</p>
              <div className="small text-light text-opacity-75">Units in completed bills</div>
            </div>
          </div>

          <div className="stat-card accent-red">
            <div className="stat-icon warning-icon"><i className="bi bi-exclamation-triangle"></i></div>
            <div className="stat-content">
              <h3>{t("dash_low_stock")}</h3>
              <p>{data.lowStockCount ?? 0}</p>
              <div className="small text-light text-opacity-75">
                {(data.lowStockCount ?? 0) > 0 ? "Products need restocking" : "All stock levels are healthy"}
              </div>
            </div>
          </div>
        </div>

        {/* Analytics Charts Row */}
        <div className="row g-3 mb-4">
          <div className="col-lg-7">
            <div className="panel-card">
              <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2">
                <div>
                  <h5 className="mb-0">
                    <i className="bi bi-bar-chart-line me-2 text-info"></i>
                    {salesView === "days"
                      ? t("dash_sales_7d")
                      : salesView === "months"
                      ? `${t("dash_sales_monthly")} (${data.selectedYear || selectedYear})`
                      : t("dash_sales_yearly")}
                  </h5>
                  <div className="small text-light text-opacity-75">
                    Period Total:{" "}
                    <strong className="text-warning" title={formatInrExact(periodRevenue)}>
                      {formatInrCompact(periodRevenue)}
                    </strong>{" "}
                    •{" "}
                    {periodOrders} order{periodOrders === 1 ? "" : "s"}
                  </div>
                </div>

                <div className="d-flex align-items-center gap-2">
                  {salesView === "months" && (
                    <select
                      className="form-select form-select-sm bg-dark text-light border-secondary"
                      style={{ width: "auto" }}
                      value={data.selectedYear || selectedYear}
                      onChange={(e) => handleYearChange(e.target.value)}
                    >
                      {availableYears.map((yr) => (
                        <option key={yr} value={yr}>
                          {yr}
                        </option>
                      ))}
                    </select>
                  )}
                  <div className="btn-group btn-group-sm" role="group" aria-label="Sales range">
                    <button
                      type="button"
                      className={`btn ${salesView === "days" ? "btn-warning text-dark fw-semibold" : "btn-outline-secondary text-light"}`}
                      onClick={() => setSalesView("days")}
                    >
                      {t("dash_tab_days")}
                    </button>
                    <button
                      type="button"
                      className={`btn ${salesView === "months" ? "btn-warning text-dark fw-semibold" : "btn-outline-secondary text-light"}`}
                      onClick={() => setSalesView("months")}
                    >
                      {t("dash_tab_months")}
                    </button>
                    <button
                      type="button"
                      className={`btn ${salesView === "years" ? "btn-warning text-dark fw-semibold" : "btn-outline-secondary text-light"}`}
                      onClick={() => setSalesView("years")}
                    >
                      {t("dash_tab_years")}
                    </button>
                  </div>
                </div>
              </div>

              <div className={`bar-chart-grid ${salesView === "months" ? "compact-bars" : ""}`}>
                {activeBars.map((pt) => {
                  const pct = Math.round(((pt.revenue || 0) / maxBarSales) * 100);
                  return (
                    <div key={pt.key} className="bar-col" title={pt.tooltip}>
                      <span className="bar-value">{formatInrChartLabel(pt.revenue)}</span>
                      <div className="bar-fill" style={{ height: `${Math.max(4, pct)}%` }}></div>
                      <span className="bar-label">{pt.label}</span>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>

          <div className="col-lg-5">
            <div className="panel-card">
              <h5 className="mb-3">
                <i className="bi bi-pie-chart me-2 text-warning"></i>
                {t("dash_payment_split")}
              </h5>
              {Object.entries(paymentBreakdown).map(([method, amount]) => {
                const pct = Math.round(((amount || 0) / totalPaymentVol) * 100);
                return (
                  <div key={method} className="mb-2">
                    <div className="d-flex justify-content-between small">
                      <span>{method}</span>
                      <span title={formatInrExact(amount, 0)}>
                        {formatInrCompact(amount)} ({pct}%)
                      </span>
                    </div>
                    <div className="progress" style={{ height: "7px" }}>
                      <div
                        className={`progress-bar ${
                          method === "CASH" ? "bg-success" : method === "UPI" ? "bg-primary" : "bg-info"
                        }`}
                        style={{ width: `${pct}%` }}
                      ></div>
                    </div>
                  </div>
                );
              })}

              <hr className="border-secondary my-3" />
              <h6 className="small text-secondary text-uppercase">{t("dash_top_selling")}</h6>
              {(data.topSellingItems || []).length === 0 ? (
                <p className="small text-light text-opacity-75 mb-0">No completed sales in the last 30 days.</p>
              ) : (
                <ul className="list-unstyled mb-0 small">
                  {data.topSellingItems.map((it) => (
                    <li key={it.itemId || it.name} className="d-flex justify-content-between py-1 border-bottom border-secondary">
                      <span>{it.name}</span>
                      <span className="text-warning" title={formatInrExact(it.revenue, 0)}>
                        {it.quantitySold} sold ({formatInrCompact(it.revenue)})
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>
        </div>

        {mlForecast?.actualVsPredictedSeries && (
          <div className="mb-4">
            <ActualVsPredictedChart
              series={mlForecast.actualVsPredictedSeries}
              report={mlForecast.revenueForecastReport}
            />
          </div>
        )}

        {/* Multimodal AI Chatbot + Low Stock Row */}
        <div className="row g-3 mb-4">
          <div className="col-lg-7">
            <AiChatbot aiConfigured={aiConfigured} />
          </div>

          <div className="col-lg-5">
            <div className="panel-card">
              <div className="d-flex justify-content-between align-items-center mb-2">
                <h5 className="mb-0">
                  <i className="bi bi-box-seam text-warning me-2"></i>
                  {t("dash_low_stock_title")}
                </h5>
                <button
                  className="btn btn-outline-warning btn-sm"
                  onClick={handleGenerateRestock}
                  disabled={restockLoading}
                >
                  {restockLoading ? "Planning..." : t("dash_ai_restock")}
                </button>
              </div>

              {(data.lowStockItems || []).length === 0 ? (
                <p className="small text-success mb-2">All inventory items are above alert thresholds.</p>
              ) : (
                <ul className="list-unstyled small mb-2">
                  {data.lowStockItems.slice(0, 5).map((item) => (
                    <li key={item.itemId} className="d-flex justify-content-between py-1 border-bottom border-secondary">
                      <span>{item.name}</span>
                      <span className={`badge ${item.stockQuantity <= 0 ? "bg-danger" : "bg-warning text-dark"}`}>
                        {item.stockQuantity} left (min {item.lowStockThreshold})
                      </span>
                    </li>
                  ))}
                </ul>
              )}

              {restockPlan && (
                <div className="bg-dark border border-warning rounded p-2 small mt-2">
                  <div className="d-flex justify-content-between mb-1">
                    <strong>Urgency: {restockPlan.urgencyLevel}</strong>
                  </div>
                  <p className="mb-1 text-light text-opacity-75">{restockPlan.summary}</p>
                  {(restockPlan.recommendations || []).map((rec, idx) => (
                    <div key={idx} className="border-top border-secondary pt-1 mt-1">
                      <strong className="text-warning">{rec.itemName}</strong>: Order +{rec.suggestedReorderQty} units
                      <div className="text-light text-opacity-75">{rec.reason}</div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>

        {/* Recent Orders */}
        <div className="recent-orders-card">
          <h4 className="mb-2">
            <i className="bi bi-clock-history me-2 text-info"></i>
            {t("dash_recent_orders")}
          </h4>
          <div className="orders-table-container">
            <table className="orders-table">
              <thead>
                <tr>
                  <th>Order Id</th>
                  <th>Customer</th>
                  <th>Amount</th>
                  <th>Payment</th>
                  <th>Status</th>
                  <th>Time</th>
                </tr>
              </thead>
              <tbody>
                {(data.recentOrders || []).map((order) => (
                  <tr key={order.orderId}>
                    <td>{order.orderId}</td>
                    <td>{order.customerName}</td>
                    <td>{formatInrExact(order.grandTotal)}</td>
                    <td>
                      <span className="badge bg-info text-dark">{order.paymentMethod}</span>
                    </td>
                    <td>
                      <span
                        className={`badge ${
                          order.paymentDetails?.status === "COMPLETED"
                            ? "bg-success"
                            : order.paymentDetails?.status === "REFUNDED"
                            ? "bg-secondary"
                            : "bg-warning text-dark"
                        }`}
                      >
                        {order.paymentDetails?.status || "PENDING"}
                      </span>
                    </td>
                    <td>
                      {new Date(order.createdAt).toLocaleTimeString([], {
                        hour: "2-digit",
                        minute: "2-digit",
                      })}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
};

export default Dashboard;
