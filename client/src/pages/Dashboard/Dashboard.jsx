import { useContext, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import "./Dashboard.css";
import { AppContext } from "../../context/AppContext";
import { assets } from "../../assets/assets";
import { fetchDashboardData } from "../../service/Dashboard";
import {
  fetchAiStatus,
  fetchDemandForecast,
  generateRestockPlan,
} from "../../service/AiService";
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
  const [forecast, setForecast] = useState(null);
  const [forecastLoading, setForecastLoading] = useState(true);
  const [forecastError, setForecastError] = useState("");
  const [salesView, setSalesView] = useState("days");
  const [selectedYear, setSelectedYear] = useState(new Date().getFullYear());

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

  const loadForecast = async (force = false) => {
    setForecastLoading(true);
    setForecastError("");
    try {
      const res = await fetchDemandForecast(force, aiLang);
      setForecast(res.data);
    } catch (error) {
      const message = error.response?.data?.message || "Failed to load demand forecast";
      setForecastError(message);
      toast.error(message);
    } finally {
      setForecastLoading(false);
    }
  };

  useEffect(() => {
    const loadCore = async () => {
      try {
        const [dashRes, aiRes] = await Promise.allSettled([
          fetchDashboardData(),
          fetchAiStatus(),
        ]);
        if (dashRes.status === "fulfilled") {
          setData(dashRes.value.data);
        } else {
          toast.error("Unable to load dashboard data");
        }
        if (aiRes.status === "fulfilled") {
          setAiConfigured(Boolean(aiRes.value.data?.configured));
        }
      } catch (error) {
        console.error(error);
        toast.error("Unable to view dashboard data");
      } finally {
        setLoading(false);
      }
    };

    loadCore();
  }, []);

  useEffect(() => {
    let active = true;
    setForecastLoading(true);
    fetchDemandForecast(false, aiLang)
      .then((res) => {
        if (active) {
          setForecast(res.data);
          setForecastError("");
        }
      })
      .catch((error) => {
        if (active) {
          setForecastError(error.response?.data?.message || "Forecast is temporarily unavailable.");
        }
      })
      .finally(() => {
        if (active) setForecastLoading(false);
      });
    return () => {
      active = false;
    };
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
      <div className="dashboard-loading">
        <div className="spinner-border text-warning" role="status"></div>
        <div>Loading dashboard analytics...</div>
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
          tooltip: `${m.label} ${data.selectedYear || selectedYear}: ₹${m.revenue || 0} (${m.orderCount || 0} orders)`,
        }))
      : salesView === "years"
      ? yearlySales.map((y) => ({
          key: y.periodKey,
          label: y.label,
          revenue: y.revenue || 0,
          orderCount: y.orderCount || 0,
          tooltip: `Year ${y.label}: ₹${y.revenue || 0} (${y.orderCount || 0} orders)`,
        }))
      : salesLast7Days.map((d) => ({
          key: d.date,
          label: d.date.slice(5),
          revenue: d.revenue || 0,
          orderCount: d.orderCount || 0,
          tooltip: `${d.date}: ₹${d.revenue || 0} (${d.orderCount || 0} orders)`,
        }));

  const maxBarSales = Math.max(1, ...activeBars.map((b) => b.revenue || 0));
  const periodRevenue = activeBars.reduce((sum, b) => sum + (b.revenue || 0), 0);
  const periodOrders = activeBars.reduce((sum, b) => sum + (b.orderCount || 0), 0);
  const formatCurrency = (amount, maximumFractionDigits = 2) =>
    new Intl.NumberFormat("en-IN", {
      style: "currency",
      currency: "INR",
      minimumFractionDigits: maximumFractionDigits === 0 ? 0 : 2,
      maximumFractionDigits,
    }).format(Number(amount) || 0);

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
              alt="Shop Logo"
              width={50}
              height={50}
              className="rounded-3 object-fit-cover border border-warning border-opacity-50"
              onError={(e) => {
                e.currentTarget.src = assets.logo;
              }}
            />
            <div>
              <div className="d-flex align-items-center gap-2 flex-wrap">
                <h4 className="mb-0 fw-bold text-white">
                  {storeSettings?.shopName || "Retail POS Store"}
                </h4>
                <span className="badge bg-success bg-opacity-75 text-white small">
                  ● Store Live
                </span>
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

        {/* Earnings & KPI Cards */}
        <div className="stats-grid">
          <div className="stat-card">
            <div className="stat-icon">
              <i className="bi bi-currency-rupee"></i>
            </div>
            <div className="stat-content">
              <h3>{t("dash_today_sales")}</h3>
              <p>{formatCurrency(data.todaySales)}</p>
              <div className="small text-light text-opacity-75">
                {data.todayOrderCount ?? 0} order{data.todayOrderCount === 1 ? "" : "s"} today
              </div>
            </div>
          </div>

          <div className="stat-card accent-blue">
            <div className="stat-icon blue-icon">
              <i className="bi bi-calendar-month"></i>
            </div>
            <div className="stat-content">
              <h3>{t("dash_month_earned")}</h3>
              <p>{formatCurrency(data.monthSales ?? data.todaySales)}</p>
              <div className="small text-light text-opacity-75">
                {data.monthOrderCount ?? data.todayOrderCount ?? 0} completed orders
              </div>
            </div>
          </div>

          <div className="stat-card accent-gold">
            <div className="stat-icon gold-icon">
              <i className="bi bi-trophy"></i>
            </div>
            <div className="stat-content">
              <h3>{t("dash_total_rev")}</h3>
              <p className="text-warning">{formatCurrency(data.totalRevenue)}</p>
              <div className="small text-light text-opacity-75">
                {data.totalCompletedOrders ?? 0} orders • Avg ₹{Number(data.averageOrderValue || 0).toFixed(0)}
              </div>
            </div>
          </div>

          <div className="stat-card">
            <div className="stat-icon blue-icon">
              <i className="bi bi-wallet2"></i>
            </div>
            <div className="stat-content">
              <h3>{t("dash_year_earned")}</h3>
              <p>{formatCurrency(data.yearSales ?? data.totalRevenue)}</p>
              <div className="small text-info">
                Cash {formatCurrency(data.cashEarnedTotal, 0)} · UPI {formatCurrency(data.upiEarnedTotal, 0)}
              </div>
            </div>
          </div>

          <div className="stat-card accent-red">
            <div className="stat-icon warning-icon">
              <i className="bi bi-exclamation-triangle"></i>
            </div>
            <div className="stat-content">
              <h3>{t("dash_low_stock")}</h3>
              <p>{data.lowStockCount ?? 0}</p>
              <div className="small text-light text-opacity-75">
                {(data.lowStockCount ?? 0) > 0 ? "Items need restock" : "All stock healthy"}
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
                    Period Total: <strong className="text-warning">₹{periodRevenue.toFixed(0)}</strong> •{" "}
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
                      <span className="bar-value">₹{Math.round(pt.revenue || 0)}</span>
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
                      <span>₹{Number(amount || 0).toFixed(0)} ({pct}%)</span>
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
                      <span className="text-warning">{it.quantitySold} sold (₹{Number(it.revenue).toFixed(0)})</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>
        </div>

        {/* Demand Forecasting, Forecast Accuracy & Market Insights (loads asynchronously) */}
        {!forecast && forecastLoading && (
          <div className="panel-card border border-warning border-opacity-25 mb-4 d-flex align-items-center justify-content-between">
            <div>
              <h5 className="mb-1">
                <i className="bi bi-cpu text-warning me-2"></i>
                Demand Forecasting &amp; Market Intelligence
              </h5>
              <div className="small text-light text-opacity-75">
                Computing 7-day / 30-day SKU demand &amp; market basket pairs...
              </div>
            </div>
            <div className="spinner-border spinner-border-sm text-warning"></div>
          </div>
        )}

        {!forecast && !forecastLoading && (
          <div className="panel-card border border-secondary mb-4 d-flex flex-wrap align-items-center justify-content-between gap-3">
            <div>
              <h5 className="mb-1 text-white">
                <i className="bi bi-cpu text-warning me-2"></i>
                Demand Forecasting &amp; Market Intelligence
              </h5>
              <div className="small text-light text-opacity-75">
                {forecastError || "No forecast is available yet. Try again when the service is ready."}
              </div>
            </div>
            <button
              className="btn btn-outline-warning btn-sm"
              onClick={() => loadForecast(true)}
              disabled={forecastLoading}
            >
              {forecastLoading ? "Loading..." : "Try again"}
            </button>
          </div>
        )}

        {forecast && (
          <div className="panel-card border border-warning border-opacity-25 mb-4">
            <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3 pb-2 border-bottom border-secondary">
              <div>
                <h5 className="mb-1 text-white">
                  <i className="bi bi-cpu text-warning me-2"></i>
                  {t("dash_forecast_title")}
                </h5>
                <div className="small text-light text-opacity-75">
                  7-day and 30-day demand estimates, stock cover, and frequently paired items
                </div>
              </div>
              <div className="d-flex align-items-center gap-2 flex-wrap">
                <span className="badge px-3 py-2 bg-warning text-dark">Forecast Accuracy Target: 90%</span>
                {forecast.forecastAccuracyPercent == null
                  && !(forecast.itemForecasts || []).some((item) => item.backtestedAccuracyPercent != null) && (
                    <span className="small text-light text-opacity-75">
                      Measured accuracy will appear as sales history builds.
                    </span>
                  )}
                {forecast.forecastAccuracyPercent != null && (
                  <span className="badge px-3 py-2 bg-info text-dark">
                    <span title={`${forecast.accuracyMethod || "Historical holdout backtest"}. Evaluated ${forecast.accuracySampleUnits || 0} units on ${forecast.accuracySampleSalesDays || 0} sales days.`}>
                      Store backtest: {forecast.forecastAccuracyPercent}%
                    </span>
                  </span>
                )}
                <button
                  className="btn btn-outline-warning btn-sm"
                  onClick={() => loadForecast(true)}
                  disabled={forecastLoading}
                >
                  {forecastLoading ? "Updating..." : t("dash_refresh_forecast")}
                </button>
              </div>
            </div>

            <div className="row g-3">
              {/* Left: Clean Predicted Items with 1-Point Why */}
              <div className="col-lg-8">
                <div className="d-flex flex-column gap-2">
                  {(forecast.itemForecasts || []).length === 0 ? (
                    <div className="bg-dark border border-secondary rounded-3 p-3 text-light text-opacity-75">
                      No catalog items are available to forecast yet.
                    </div>
                  ) : (forecast.itemForecasts || []).slice(0, 5).map((item, idx) => (
                    <div
                      key={item.itemId}
                      className="bg-dark border border-secondary rounded-3 p-3 d-flex flex-wrap align-items-center justify-content-between gap-2"
                    >
                      <div style={{ minWidth: "200px", flex: "1 1 240px" }}>
                        <div className="d-flex align-items-center gap-2 flex-wrap">
                          <span className="badge bg-secondary">#{idx + 1}</span>
                          <span className="fw-bold text-white">{item.name}</span>
                          {item.backtestedAccuracyPercent != null && (
                            <span
                              className="badge bg-info text-dark"
                              title={`${forecast.itemAccuracyMethod || "Historical per-item holdout score"}. This item: ${item.accuracySampleUnits} units across ${item.accuracySampleSalesDays} sales days.`}
                            >
                              Backtested: {item.backtestedAccuracyPercent}%
                            </span>
                          )}
                          <span
                            className={`badge ${
                              item.trend === "RISING"
                                ? "bg-success"
                                : item.trend === "DECLINING"
                                ? "bg-danger"
                                : "bg-info text-dark"
                            }`}
                          >
                            {item.trend}
                          </span>
                        </div>
                        <div className="small text-light text-opacity-75 mt-1">
                          <i className="bi bi-lightbulb text-warning me-1"></i>
                          {item.whyReason || "Estimated from recent sales velocity"}
                        </div>
                      </div>

                      <div className="d-flex align-items-center gap-3 flex-wrap">
                        <div className="text-end">
                          <div className="fw-bold text-warning">
                            {item.predictedNext7Days} units <small className="text-light text-opacity-75">/ 7d</small>
                          </div>
                          <div className="small text-light text-opacity-75">
                            {item.predictedNext30Days} units / 30d
                          </div>
                        </div>

                        <div className="text-end" style={{ minWidth: "88px" }}>
                          <span className={`badge d-block mb-1 ${item.daysUntilStockout <= 7 ? "bg-danger" : "bg-secondary"}`}>
                            Stock: {item.currentStock} ({item.daysUntilStockout >= 99 ? "OK" : `${item.daysUntilStockout}d`})
                          </span>
                          <span className={`small fw-bold ${item.suggestedReorderQty > 0 ? "text-info" : "text-success"}`}>
                            {item.suggestedReorderQty > 0 ? `Reorder +${item.suggestedReorderQty}` : "Stock OK"}
                          </span>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              {/* Right: Concise 1-Point Picks & Quick Action */}
              <div className="col-lg-4">
                <div className="bg-dark border border-secondary rounded-3 p-3 h-100 d-flex flex-column justify-content-between">
                  <div>
                    <h6 className="small text-uppercase text-warning fw-bold mb-2">
                      <i className="bi bi-bullseye me-1"></i>
                      Next-Order Quick Picks
                    </h6>
                    {forecast.marketInsights && Array.isArray(forecast.marketInsights.nextHotItems) && (
                      <ul className="list-unstyled small mb-3 d-flex flex-column gap-2">
                        {forecast.marketInsights.nextHotItems.map((h, i) => (
                          <li key={i} className="p-2 rounded bg-secondary bg-opacity-25 border border-secondary text-light">
                            <i className="bi bi-arrow-up-right-circle text-info me-2"></i>
                            {h}
                          </li>
                        ))}
                      </ul>
                    )}
                    {forecast.marketInsights?.pricingAndStockAction && (
                      <div className="p-2 rounded bg-warning bg-opacity-10 border border-warning border-opacity-50 small text-warning">
                        <strong>Action:</strong> {forecast.marketInsights.pricingAndStockAction}
                      </div>
                    )}
                  </div>

                  {(forecast.marketBundles || []).length > 0 && (
                    <div className="border-top border-secondary pt-2 mt-3 small">
                      <strong className="text-success d-block mb-1">
                        Frequently Bought Together:
                      </strong>
                      {forecast.marketBundles.slice(0, 3).map((b, idx) => (
                        <div key={idx} className="d-flex justify-content-between py-1">
                          <span className="text-light">{b.combo}</span>
                          <span className="badge bg-success">Together in {b.confidencePercent}% of bills</span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            </div>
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
                    <td>₹{Number(order.grandTotal || 0).toFixed(2)}</td>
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
