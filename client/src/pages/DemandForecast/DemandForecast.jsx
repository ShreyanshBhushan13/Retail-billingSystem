import { useContext, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { AppContext } from "../../context/AppContext";
import { fetchDemandForecast } from "../../service/AiService";
import { fetchCustomerSegments } from "../../service/CustomerService";
import ActualVsPredictedChart from "../../components/ActualVsPredictedChart/ActualVsPredictedChart";
import { formatInrExact } from "../../util/formatCurrency";
import "./DemandForecast.css";

const DemandForecast = () => {
  const { languageMeta, auth } = useContext(AppContext);
  const aiLang = languageMeta?.aiName || "English";
  const [forecast, setForecast] = useState(null);
  const [segments, setSegments] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [query, setQuery] = useState("");
  const [category, setCategory] = useState("all");
  const [recoveryFilter, setRecoveryFilter] = useState("recovery");

  const loadForecast = async (force = false) => {
    setLoading(true);
    setError("");
    for (let attempt = 0; attempt < 2; attempt += 1) {
      try {
        const [response, segRes] = await Promise.all([
          fetchDemandForecast(force, aiLang),
          fetchCustomerSegments().catch(() => ({ data: null })),
        ]);
        setForecast(response.data);
        if (segRes?.data) setSegments(segRes.data);
        setLoading(false);
        return;
      } catch (requestError) {
        const isNetworkError = !requestError.response;
        if (isNetworkError && attempt === 0) {
          await new Promise((resolve) => window.setTimeout(resolve, 900));
          continue;
        }
        setError(requestError.response?.data?.message
          || (isNetworkError
            ? "Could not connect to the store server. Please check that the server is running and try again."
            : "Unable to load demand forecast right now. Please try again."));
        setLoading(false);
      }
    }
  };

  useEffect(() => {
    loadForecast();
    // Initial load also follows the selected AI language.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [aiLang]);

  const needsRecovery = (item) =>
    Boolean(item.needsImmediateRecovery)
    || Number(item.suggestedReorderQty) > 0
    || Number(item.currentStock) <= Number(item.lowStockThreshold ?? 5)
    || Number(item.daysUntilStockout) <= 7;

  const products = useMemo(() => forecast?.itemForecasts || [], [forecast]);
  const categories = useMemo(
    () => [...new Set(products.map((item) => item.categoryName).filter(Boolean))].sort((a, b) => a.localeCompare(b)),
    [products],
  );
  const filteredProducts = useMemo(() => {
    const normalizedQuery = query.trim().toLocaleLowerCase();
    return products.filter((item) => {
      if (recoveryFilter === "recovery" && !needsRecovery(item)) {
        return false;
      }
      const matchesQuery = !normalizedQuery
        || [item.name, item.sku, item.categoryName].some((value) => value?.toLocaleLowerCase().includes(normalizedQuery));
      return matchesQuery && (category === "all" || item.categoryName === category);
    });
  }, [products, query, category, recoveryFilter]);

  const expectedUnits = products.reduce((total, item) => total + (Number(item.predictedNext7Days) || 0), 0);
  const reorderCount = products.filter((item) => Number(item.suggestedReorderQty) > 0).length;
  const completedOrders = Number(forecast?.evaluatedOrders90d) || 0;

  return (
    <main className="demand-forecast-page">
      <div className="demand-forecast-content">
        <header className="forecast-hero">
          <div className="forecast-hero-copy">
            <span className="forecast-eyebrow"><i className="bi bi-graph-up-arrow me-2" aria-hidden="true" />Inventory planning</span>
            <h1>Product demand forecast</h1>
          </div>
          <button className="btn btn-warning fw-semibold" type="button" onClick={() => loadForecast(true)} disabled={loading}>
            <i className={`bi ${loading ? "bi-arrow-repeat" : "bi-arrow-clockwise"} me-2`} aria-hidden="true" />
            {loading ? "Updating…" : "Refresh forecast"}
          </button>
        </header>

        {error && (
          <div className="alert alert-danger d-flex flex-wrap align-items-center justify-content-between gap-2" role="alert">
            <span>{error}</span>
            <button className="btn btn-outline-light btn-sm" type="button" onClick={() => loadForecast(true)} disabled={loading}>Try again</button>
          </div>
        )}

        {loading && !forecast && (
          <div className="row g-3 mt-2 placeholder-glow">
            {[1, 2, 3].map((idx) => (
              <div key={idx} className="col-md-4">
                <div className="card bg-dark border-secondary p-3 rounded-4">
                  <span className="placeholder col-7 mb-2 rounded"></span>
                  <span className="placeholder col-5 mb-2 rounded"></span>
                  <span className="placeholder col-10 rounded"></span>
                </div>
              </div>
            ))}
          </div>
        )}

        {(forecast || loading) && <section className="forecast-stat-grid" aria-label="Forecast summary">
          <article className="forecast-stat-card">
            <span className="forecast-stat-icon"><i className="bi bi-box-seam" aria-hidden="true" /></span>
            <div><span>Active products</span><strong>{loading && !forecast ? "—" : products.length}</strong></div>
          </article>
          <article className="forecast-stat-card">
            <span className="forecast-stat-icon blue"><i className="bi bi-cart-check" aria-hidden="true" /></span>
            <div><span>Expected units · next 7 days</span><strong>{loading && !forecast ? "—" : expectedUnits}</strong></div>
          </article>
          <article className="forecast-stat-card">
            <span className="forecast-stat-icon red"><i className="bi bi-exclamation-triangle" aria-hidden="true" /></span>
            <div><span>Products to review for reorder</span><strong>{loading && !forecast ? "—" : reorderCount}</strong></div>
          </article>
          <article className="forecast-stat-card">
            <span className="forecast-stat-icon violet"><i className="bi bi-receipt" aria-hidden="true" /></span>
            <div><span>Completed bills checked · 90 days</span><strong>{loading && !forecast ? "—" : completedOrders}</strong></div>
          </article>
        </section>}

        {forecast && (
          <section className="row g-3 mb-3">
            <div className="col-lg-8">
              <ActualVsPredictedChart
                series={forecast.actualVsPredictedSeries || []}
                report={forecast.revenueForecastReport || null}
              />
            </div>
            <div className="col-lg-4">
              <div className="p-3 rounded-4 bg-dark border border-warning h-100 d-flex flex-column justify-content-between">
                <div>
                  <h6 className="text-warning fw-bold mb-2">
                    <i className="bi bi-stars me-1"></i>
                    AI Forecast Explanation
                  </h6>
                  <ul className="small text-light ps-3 mb-2">
                    {(forecast.marketInsights?.nextHotItems || []).map((line, i) => (
                      <li key={i} className="mb-1">{line}</li>
                    ))}
                  </ul>
                  {forecast.marketInsights?.pricingAndStockAction && (
                    <div className="p-2 rounded bg-warning bg-opacity-10 border border-warning small text-warning">
                      <strong>Action:</strong> {forecast.marketInsights.pricingAndStockAction}
                    </div>
                  )}
                </div>
                <div className="small text-secondary mt-2">
                  Model: {forecast.modelMethod}
                </div>
              </div>
            </div>
          </section>
        )}

        {segments && (
          <section className="p-3 rounded-4 bg-dark border border-secondary mb-3">
            <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
              <div>
                <h5 className="mb-0 text-light fw-bold">
                  <i className="bi bi-people me-2 text-warning"></i>
                  Customer Segmentation (RFM + K-Means)
                </h5>
                <div className="small text-secondary">
                  {segments.method} • {segments.totalCustomers} repeat/identified customer(s)
                </div>
              </div>
            </div>
            <div className="row g-2 mb-3">
              {(segments.segmentSummary || []).map((seg) => (
                <div key={seg.segment} className="col-6 col-md-3">
                  <div className="p-2 rounded-3 bg-secondary bg-opacity-10 border border-secondary h-100">
                    <div className="d-flex justify-content-between align-items-center">
                      <span className="fw-bold text-warning small">{seg.segment}</span>
                      <span className="badge bg-dark border border-secondary">{seg.count}</span>
                    </div>
                    <div className="small text-light mt-1">{formatInrExact(seg.totalSpend || 0)}</div>
                    <div className="text-secondary mt-1" style={{ fontSize: "0.7rem" }}>{seg.action}</div>
                  </div>
                </div>
              ))}
            </div>
            {(segments.customers || []).length > 0 && (
              <div className="table-responsive" style={{ maxHeight: "220px" }}>
                <table className="table table-dark table-sm align-middle mb-0 small">
                  <thead>
                    <tr className="text-secondary">
                      <th>Customer</th>
                      <th>Segment</th>
                      <th>Recency</th>
                      <th>Orders</th>
                      <th className="text-end">Total Spend</th>
                    </tr>
                  </thead>
                  <tbody>
                    {segments.customers.slice(0, 12).map((c, idx) => (
                      <tr key={`${c.phone}-${idx}`}>
                        <td>{c.name} {c.phone ? <span className="text-secondary">({c.phone})</span> : ""}</td>
                        <td><span className="badge bg-warning text-dark">{c.segment}</span></td>
                        <td>{c.recencyDays}d ago</td>
                        <td>{c.frequency}</td>
                        <td className="text-end">{formatInrExact(c.monetary)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        )}

        {(forecast || loading) && <section className="forecast-products-panel">
          <div className="forecast-products-heading">
            <div>
              <h2>Forecast by product</h2>
            </div>
            {forecast?.forecastAccuracyPercent != null && (
              <span className="badge bg-info text-dark px-3 py-2" title={forecast.accuracyMethod}>
                Historical backtest: {forecast.forecastAccuracyPercent}%
              </span>
            )}
          </div>

          <div className="forecast-filters">
            <label className="forecast-search">
              <i className="bi bi-search" aria-hidden="true" />
              <span className="visually-hidden">Search products</span>
              <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search product, SKU, or category" />
            </label>
            <label className="visually-hidden" htmlFor="forecast-scope">Filter by stock status</label>
            <select id="forecast-scope" className="form-select" value={recoveryFilter} onChange={(event) => setRecoveryFilter(event.target.value)}>
              <option value="recovery">Immediate recovery needed</option>
              <option value="all">All products</option>
            </select>
            <label className="visually-hidden" htmlFor="forecast-category">Filter by category</label>
            <select id="forecast-category" className="form-select" value={category} onChange={(event) => setCategory(event.target.value)}>
              <option value="all">All categories</option>
              {categories.map((name) => <option key={name} value={name}>{name}</option>)}
            </select>
          </div>

          {loading && !forecast ? (
            <div className="forecast-empty" role="status"><span className="spinner-border spinner-border-sm text-warning me-2" />Loading product forecasts…</div>
          ) : filteredProducts.length === 0 ? (
            <div className="forecast-empty">
              <i className="bi bi-box2 fs-2 d-block mb-2" aria-hidden="true" />
              {products.length === 0 ? (
                <>
                  <div>No active products found in the database.</div>
                  {auth?.role === "ROLE_ADMIN" && <Link className="btn btn-outline-warning btn-sm mt-3" to="/items">Manage products</Link>}
                </>
              ) : recoveryFilter === "recovery" ? (
                <>
                  <div>All products in this view have healthy stock — no immediate recovery needed.</div>
                  <button type="button" className="btn btn-outline-warning btn-sm mt-3" onClick={() => setRecoveryFilter("all")}>
                    Show all products
                  </button>
                </>
              ) : "No products match this search."}
            </div>
          ) : (
            <div className="forecast-product-list">
              {filteredProducts.map((item) => {
                const reorder = Number(item.suggestedReorderQty) || 0;
                const daysLeft = Number(item.daysUntilStockout);
                const coverLabel = !Number.isFinite(daysLeft) || daysLeft >= 99 ? "90+ days" : `${Math.max(0, Math.ceil(daysLeft))} days`;
                return (
                  <article className="forecast-product-card" key={item.itemId}>
                    <div className="forecast-product-identity">
                      <div className="forecast-product-mark"><i className="bi bi-upc-scan" aria-hidden="true" /></div>
                      <div className="min-w-0">
                        <h3>{item.name}</h3>
                        <p>{item.sku || "No SKU"}{item.categoryName ? ` · ${item.categoryName}` : ""}</p>
                      </div>
                      <span className={`forecast-trend ${item.trend?.toLowerCase() || "steady"}`}>{item.trend || "STEADY"}</span>
                    </div>
                    <div className="forecast-product-metrics">
                      <div><span>Current stock</span><strong>{item.currentStock} units</strong></div>
                      <div><span>Expected · 7 days</span><strong>{item.predictedNext7Days} units</strong></div>
                      <div><span>Expected · 30 days</span><strong>{item.predictedNext30Days} units</strong></div>
                      <div><span>Estimated stock cover</span><strong>{coverLabel}</strong></div>
                    </div>
                    <footer className="forecast-product-footer">
                      <span><i className="bi bi-info-circle me-1" aria-hidden="true" />{item.whyReason}</span>
                      <strong className={reorder > 0 ? "text-warning" : "text-success"}>
                        {reorder > 0 ? `Review reorder · ${reorder} units` : "Stock level looks sufficient"}
                      </strong>
                    </footer>
                  </article>
                );
              })}
            </div>
          )}

        </section>}
      </div>
    </main>
  );
};

export default DemandForecast;
