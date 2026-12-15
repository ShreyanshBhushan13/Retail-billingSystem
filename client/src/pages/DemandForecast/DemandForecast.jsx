import { useContext, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { AppContext } from "../../context/AppContext";
import { fetchDemandForecast } from "../../service/AiService";
import { fetchCustomerLedger, fetchCustomerSegments, fetchSegmentCustomerOrders } from "../../service/CustomerService";
import ActualVsPredictedChart from "../../components/ActualVsPredictedChart/ActualVsPredictedChart";
import { formatInrExact } from "../../util/formatCurrency";
import "./DemandForecast.css";

const normalizeSegments = (data) => {
  if (!data) return null;
  const summary = new Map();
  (data.segmentSummary || []).forEach((segment) => {
    const name = segment.segment === "Champions" ? "Loyal" : segment.segment;
    const current = summary.get(name) || { segment: name, count: 0, totalSpend: 0 };
    current.count += Number(segment.count) || 0;
    current.totalSpend += Number(segment.totalSpend) || 0;
    summary.set(name, current);
  });
  return {
    ...data,
    segmentSummary: ["Loyal", "Potential", "At-Risk"].map((name) => ({
      ...summary.get(name),
      segment: name,
      count: summary.get(name)?.count || 0,
      totalSpend: summary.get(name)?.totalSpend || 0,
    })),
    customers: (data.customers || []).map((customer) => ({
      ...customer,
      segment: customer.segment === "Champions" ? "Loyal" : customer.segment,
    })),
  };
};

const CustomerInsights = ({ segments, onOpenCustomer }) => (
  <section className="forecast-customer-insights" aria-labelledby="forecast-customer-title">
    <header className="forecast-customer-heading">
      <span className="forecast-customer-icon"><i className="bi bi-people" aria-hidden="true" /></span>
      <span><h2 id="forecast-customer-title">Customer segments</h2><small>{segments.totalCustomers} customers grouped by buying activity</small></span>
    </header>
    <div className="forecast-segment-grid">
      {(segments.segmentSummary || []).map((segment) => (
        <article key={segment.segment} className={`forecast-segment-card ${segment.segment.toLowerCase().replace(/[^a-z]+/g, "-")}`}>
          <div className="forecast-segment-topline"><span>{segment.segment}</span><strong>{segment.count}</strong></div>
          <strong className="forecast-segment-spend">{formatInrExact(segment.totalSpend || 0)}</strong>
          <small>Total spend</small>
        </article>
      ))}
    </div>
    {(segments.customers || []).length > 0 && (
      <details className="forecast-customer-list">
        <summary><span>View customer list</span><span>{segments.customers.length} customers <i className="bi bi-chevron-down" aria-hidden="true" /></span></summary>
        <div className="table-responsive forecast-customer-table-wrap">
          <table className="table table-dark align-middle mb-0 forecast-customer-table">
            <thead><tr><th>Customer</th><th>Segment</th><th>Recency</th><th>Orders</th><th className="text-end">Total spend</th></tr></thead>
            <tbody>
              {segments.customers.map((customer, index) => (
                <tr key={`${customer.phone || customer.name}-${index}`}>
                  <td>
                    <button type="button" className="forecast-customer-link" onClick={() => onOpenCustomer(customer)}>
                      <span>{customer.name}</span><small>View orders <i className="bi bi-arrow-up-right" aria-hidden="true" /></small>
                    </button>
                    {customer.phone ? <span className="text-secondary ms-1">({customer.phone})</span> : ""}
                  </td>
                  <td><span className="badge bg-warning text-dark">{customer.segment}</span></td>
                  <td>{customer.recencyDays}d ago</td>
                  <td>{customer.frequency}</td>
                  <td className="text-end">{formatInrExact(customer.monetary)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    )}
  </section>
);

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
  const [selectedCustomer, setSelectedCustomer] = useState(null);
  const [customerOrders, setCustomerOrders] = useState([]);
  const [customerOrdersLoading, setCustomerOrdersLoading] = useState(false);
  const [customerOrdersError, setCustomerOrdersError] = useState("");
  const [expandedOrderId, setExpandedOrderId] = useState(null);

  const openCustomerOrders = async (customer) => {
    setSelectedCustomer(customer);
    setCustomerOrders([]);
    setCustomerOrdersError("");
    setExpandedOrderId(null);
    setCustomerOrdersLoading(true);
    try {
      const response = customer.phone
        ? await fetchCustomerLedger(customer.phone)
        : await fetchSegmentCustomerOrders({ name: customer.name });
      setCustomerOrders(response.data?.orders || []);
    } catch (requestError) {
      setCustomerOrdersError(requestError.response?.data?.message
        || (!requestError.response ? "Could not connect to the store server. Please try again." : "Could not load this customer's past orders."));
    } finally {
      setCustomerOrdersLoading(false);
    }
  };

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
        if (segRes?.data) setSegments(normalizeSegments(segRes.data));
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
  const expectedRevenue = Number(forecast?.revenueForecastReport?.next7DaysPredictedRevenue) || 0;

  return (
    <main className="demand-forecast-page">
      <div className="demand-forecast-content">
        <header className="forecast-hero">
          <div className="forecast-hero-copy">
            <span className="forecast-eyebrow"><i className="bi bi-graph-up-arrow me-2" aria-hidden="true" />INVENTORY PLANNING</span>
            <h1>Demand forecast</h1>
            <p>Plan replenishment with expected sales and stock risk for the next 7 days.</p>
          </div>
          <button className="forecast-refresh-button" type="button" onClick={() => loadForecast(true)} disabled={loading}>
            <i className={`bi ${loading ? "bi-arrow-repeat" : "bi-arrow-clockwise"}`} aria-hidden="true" />
            {loading ? "Updating..." : "Refresh forecast"}
          </button>
        </header>

        {error && (
          <div className="alert alert-danger d-flex flex-wrap align-items-center justify-content-between gap-2" role="alert">
            <span>{error}</span>
            <button className="btn btn-outline-light btn-sm" type="button" onClick={() => loadForecast(true)} disabled={loading}>Try again</button>
          </div>
        )}

        {loading && !forecast && (
          <div className="forecast-loading" role="status">
            <span className="spinner-border spinner-border-sm text-warning" />
            <span>Building your forecast...</span>
          </div>
        )}

        {forecast && <section className="forecast-stat-grid" aria-label="Forecast summary">
          <article className="forecast-stat-card">
            <span className="forecast-stat-icon blue"><i className="bi bi-box-arrow-in-down" aria-hidden="true" /></span>
            <div><span>Expected demand · next 7 days</span><strong>{expectedUnits} <small>units</small></strong></div>
          </article>
          <article className="forecast-stat-card">
            <span className="forecast-stat-icon red"><i className="bi bi-exclamation-triangle" aria-hidden="true" /></span>
            <div><span>Reorder suggestions</span><strong>{reorderCount}</strong></div>
          </article>
          <article className="forecast-stat-card">
            <span className="forecast-stat-icon violet"><i className="bi bi-currency-rupee" aria-hidden="true" /></span>
            <div><span>Expected revenue · next 7 days</span><strong>{formatInrExact(expectedRevenue)}</strong></div>
          </article>
        </section>}

        {forecast && (
          <section className="forecast-analysis-grid">
            <div className="forecast-chart-card">
              <ActualVsPredictedChart
                series={forecast.actualVsPredictedSeries || []}
                report={forecast.revenueForecastReport || null}
              />
            </div>
            {(forecast.marketInsights?.nextHotItems?.length > 0 || forecast.marketInsights?.pricingAndStockAction) && (
              <aside className="forecast-insight-card">
                <div>
                  <div className="forecast-insight-heading"><h2><i className="bi bi-stars" aria-hidden="true" /> AI insights</h2><span>From recent sales</span></div>
                  <ol className="forecast-insight-list">
                    {(forecast.marketInsights?.nextHotItems || []).map((line, index) => {
                      const parts = String(line).split(/\s+[-–—]\s+/, 2);
                      return (
                        <li key={`${line}-${index}`}>
                          <span className="forecast-insight-dot" aria-hidden="true" />
                          <div><strong>{parts.length > 1 ? parts[0] : "Demand signal"}</strong><p>{parts.length > 1 ? parts[1] : line}</p></div>
                        </li>
                      );
                    })}
                  </ol>
                  {forecast.marketInsights?.pricingAndStockAction && (
                    <div className="forecast-insight-action"><span><i className="bi bi-lightning-charge-fill" aria-hidden="true" /> Suggested action</span><strong>{forecast.marketInsights.pricingAndStockAction}</strong></div>
                  )}
                </div>
              </aside>
            )}
          </section>
        )}

        {segments && <CustomerInsights segments={segments} onOpenCustomer={openCustomerOrders} />}

        {selectedCustomer && (
          <div className="customer-orders-overlay" role="dialog" aria-modal="true" aria-labelledby="customer-orders-title" tabIndex={-1} onMouseDown={(event) => {
            if (event.target === event.currentTarget) setSelectedCustomer(null);
          }}>
            <div className="customer-orders-dialog">
              <div className="customer-orders-modal">
                <div className="customer-orders-header">
                  <div>
                    <span className="customer-orders-eyebrow">CUSTOMER HISTORY</span>
                    <h2 id="customer-orders-title">{selectedCustomer.name}</h2>
                    <p>{selectedCustomer.phone || "Customer"} · {selectedCustomer.frequency} recorded orders</p>
                  </div>
                  <button type="button" className="customer-orders-close" aria-label="Close" onClick={() => setSelectedCustomer(null)}><i className="bi bi-x-lg" aria-hidden="true" /></button>
                </div>
                <div className="customer-orders-body">
                  {customerOrdersLoading ? (
                    <div className="customer-orders-state"><span className="spinner-border spinner-border-sm text-warning" />Loading past orders...</div>
                  ) : customerOrdersError ? (
                    <div className="customer-orders-error"><i className="bi bi-exclamation-circle" aria-hidden="true" /><span>{customerOrdersError}</span></div>
                  ) : customerOrders.length === 0 ? (
                    <div className="customer-orders-state">No previous orders found for this customer.</div>
                  ) : (
                    <div className="d-grid gap-2">
                      {customerOrders.map((order) => {
                        const isExpanded = expandedOrderId === order.orderId;
                        return (
                          <article key={order.orderId} className="customer-order-card">
                            <button type="button" className="customer-order-toggle" onClick={() => setExpandedOrderId(isExpanded ? null : order.orderId)} aria-expanded={isExpanded}>
                              <span className="d-flex flex-wrap justify-content-between gap-2">
                                <span><strong>Order {order.orderId}</strong><span className="d-block">{order.createdAt ? new Date(order.createdAt).toLocaleString() : "Date unavailable"}</span></span>
                                <span className="text-end"><strong>{formatInrExact(order.grandTotal || 0)}</strong><span className="d-block">{order.paymentDetails?.status || order.paymentMethod || "Order"} · {order.items?.length || 0} items</span></span>
                              </span>
                            </button>
                            {isExpanded && (
                              <div className="customer-order-items">
                                {(order.items || []).length ? order.items.map((item, itemIndex) => (
                                  <div key={`${item.itemId || item.name}-${itemIndex}`} className="d-flex justify-content-between gap-3 py-1 small">
                                    <span>{item.name} <span>× {item.quantity}</span></span>
                                    <span>{formatInrExact((Number(item.price) || 0) * (Number(item.quantity) || 0))}</span>
                                  </div>
                                )) : <div className="small text-secondary">No item details on this bill.</div>}
                                <div className="customer-order-total"><strong>Total</strong><strong>{formatInrExact(order.grandTotal || 0)}</strong></div>
                              </div>
                            )}
                          </article>
                        );
                      })}
                    </div>
                  )}
                </div>
              </div>
            </div>
          </div>
        )}

        {(forecast || loading) && <section className="forecast-products-panel">
          <div className="forecast-products-heading">
            <div>
              <span className="forecast-section-eyebrow">INVENTORY OUTLOOK</span>
              <h2>Stock and demand</h2>
              <p>Review expected sales, stock cover, and reorder guidance.</p>
            </div>
            <span className="forecast-result-count">{filteredProducts.length} of {products.length} products</span>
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
