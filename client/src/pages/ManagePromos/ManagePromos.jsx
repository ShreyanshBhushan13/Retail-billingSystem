import { useContext, useEffect, useState } from "react";
import toast from "react-hot-toast";
import { createPromo, deletePromo, fetchPromos, togglePromo } from "../../service/PromoService";
import { fetchAuditLogs } from "../../service/AuditService";
import { fetchTopCustomers } from "../../service/CustomerService";
import { fetchDashboardData } from "../../service/Dashboard";
import { updateLoyaltySettings } from "../../service/SettingsService";
import { AppContext } from "../../context/AppContext";
import { formatInrCompact, formatInrExact } from "../../util/formatCurrency";
import { estimateEarnedLoyaltyPoints, getStoreLoyaltyPolicy } from "../../util/loyaltyConfig";

const formatActivityEntry = (log) => {
  const action = log.action || "";
  const rawDetails = log.details || "";
  const amount = rawDetails.match(/total=([^\s]+)/i)?.[1]?.replace(/â‚¹/g, "₹");
  const itemName = rawDetails.match(/'([^']+)'/)?.[1];
  const itemCount = rawDetails.match(/items=(\d+)/i)?.[1];
  const refundReason = rawDetails.match(/reason=(.+)$/i)?.[1];

  switch (action) {
    case "VERIFY_PAYMENT":
      return {
        category: "sales",
        icon: "bi-check-circle-fill text-success",
        badgeClass: "bg-success",
        label: "Payment Received",
        summary: "The customer’s payment was confirmed.",
      };
    case "CREATE_ORDER":
      return {
        category: "sales",
        icon: "bi-bag-check-fill text-info",
        badgeClass: "bg-info text-dark",
        label: "Sale Completed",
        summary: `Sale completed${amount ? ` for ${amount}` : ""}${itemCount ? `, ${itemCount} ${itemCount === "1" ? "item" : "items"}` : ""}.`,
      };
    case "REFUND_ORDER":
      return {
        category: "sales",
        icon: "bi-arrow-counterclockwise text-warning",
        badgeClass: "bg-warning text-dark",
        label: "Refund Completed",
        summary: `Refunded${amount ? ` ${amount}` : ""}${refundReason ? ` — ${refundReason}` : ""}.`,
      };
    case "CREATE_ITEM":
    case "UPDATE_ITEM":
    case "UPDATE_STOCK":
    case "RESTOCK_ITEM":
    case "RECEIVE_STOCK":
    case "DELETE_ITEM":
      return {
        category: "inventory",
        icon: "bi-box-seam-fill text-primary",
        badgeClass: "bg-primary",
        label: action === "CREATE_ITEM" ? "Product Added" : action === "DELETE_ITEM" ? "Product Removed" : "Product Updated",
        summary: action === "CREATE_ITEM"
          ? `${itemName || "A product"} was added.`
          : action === "DELETE_ITEM"
            ? `${itemName || "A product"} was removed.`
            : action === "RESTOCK_ITEM" || action === "RECEIVE_STOCK" || action === "UPDATE_STOCK"
              ? `${itemName || "Product stock"} was updated.`
              : `${itemName || "A product"} was updated.`,
      };
    case "CREATE_PROMO":
    case "DELETE_PROMO":
    case "TOGGLE_PROMO":
      return {
        category: "settings",
        icon: "bi-tag-fill text-warning",
        badgeClass: "bg-warning text-dark",
        label: action === "CREATE_PROMO" ? "Promo Created" : action === "DELETE_PROMO" ? "Promo Removed" : "Promo Updated",
        summary: action === "CREATE_PROMO" ? "A new promotion was added." : action === "DELETE_PROMO" ? "A promotion was removed." : "Promotion details were updated.",
      };
    case "UPDATE_STORE_SETTINGS":
      return {
        category: "settings",
        icon: "bi-shop text-info",
        badgeClass: "bg-info text-dark",
        label: "Store Details Updated",
        summary: "Store information was updated.",
      };
    case "UPDATE_USER_ROLE":
    case "CREATE_USER":
    case "DELETE_USER":
      return {
        category: "settings",
        icon: "bi-person-badge text-light",
        badgeClass: "bg-secondary",
        label: action === "CREATE_USER" ? "Team Member Added" : action === "DELETE_USER" ? "Team Member Removed" : "Team Details Updated",
        summary: action === "CREATE_USER" ? "A new team member was added." : action === "DELETE_USER" ? "A team member was removed." : "Team member details were updated.",
      };
    default:
      return {
        category: "system",
        icon: "bi-activity text-secondary",
        badgeClass: "bg-secondary",
        label: "Store Update",
        summary: "A store activity was recorded.",
      };
  }
};

const ManagePromos = () => {
  const { storeSettings, setStoreSettings } = useContext(AppContext);
  const [promos, setPromos] = useState([]);
  const [logs, setLogs] = useState([]);
  const [customers, setCustomers] = useState([]);
  const [earnings, setEarnings] = useState(null);
  const [activeTab, setActiveTab] = useState("promos");
  const [activityFilter, setActivityFilter] = useState("all");
  const [activitySearch, setActivitySearch] = useState("");
  const [loyaltySaving, setLoyaltySaving] = useState(false);
  const [loyaltyDraft, setLoyaltyDraft] = useState(() => getStoreLoyaltyPolicy(storeSettings));

  useEffect(() => {
    setLoyaltyDraft(getStoreLoyaltyPolicy(storeSettings));
  }, [storeSettings]);
  const [form, setForm] = useState({
    code: "",
    discountType: "PERCENTAGE",
    discountValue: "",
    minOrderAmount: 0,
    maxDiscountAmount: "",
    expiryDate: "",
  });

  useEffect(() => {
    let ignore = false;
    async function loadAll() {
      try {
        const [pRes, lRes, cRes, dRes] = await Promise.all([
          fetchPromos(),
          fetchAuditLogs(),
          fetchTopCustomers(),
          fetchDashboardData(),
        ]);
        if (!ignore) {
          setPromos(pRes.data || []);
          setLogs(lRes.data || []);
          setCustomers(cRes.data || []);
          setEarnings(dRes.data || null);
        }
      } catch (error) {
        console.error(error);
        toast.error("Failed to load promos & earnings data");
      }
    }
    loadAll();
    return () => {
      ignore = true;
    };
  }, []);

  const handleCreatePromo = async (e) => {
    e.preventDefault();
    try {
      const payload = {
        ...form,
        discountValue: Number(form.discountValue),
        minOrderAmount: Number(form.minOrderAmount || 0),
        maxDiscountAmount: form.maxDiscountAmount ? Number(form.maxDiscountAmount) : null,
        expiryDate: form.expiryDate || null,
      };
      const res = await createPromo(payload);
      setPromos([res.data, ...promos]);
      setForm({
        code: "",
        discountType: "PERCENTAGE",
        discountValue: "",
        minOrderAmount: 0,
        maxDiscountAmount: "",
        expiryDate: "",
      });
      toast.success("Promo code created");
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to create promo");
    }
  };

  const handleToggle = async (id) => {
    try {
      const res = await togglePromo(id);
      setPromos((prev) => prev.map((p) => (p.id === id ? res.data : p)));
      toast.success("Promo status updated");
    } catch {
      toast.error("Failed to toggle promo");
    }
  };

  const handleToggleLoyalty = async () => {
    setLoyaltySaving(true);
    try {
      const nextEnabled = !loyaltyDraft.toggledOn;
      const res = await updateLoyaltySettings({ loyaltyEnabled: nextEnabled });
      setStoreSettings(res.data);
      toast.success(nextEnabled ? "Loyalty points program activated" : "Loyalty points program paused");
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to update loyalty program");
    } finally {
      setLoyaltySaving(false);
    }
  };

  const handleSaveLoyaltyRules = async (e) => {
    e.preventDefault();
    setLoyaltySaving(true);
    try {
      const res = await updateLoyaltySettings({
        loyaltyEnabled: loyaltyDraft.toggledOn,
        loyaltyEarnPercent: Number(loyaltyDraft.earnPercent),
        loyaltyPointValue: Number(loyaltyDraft.pointValue),
        loyaltyMinOrderAmount: Number(loyaltyDraft.minOrderAmount || 0),
        loyaltyValidUntil: loyaltyDraft.validUntil || null,
      });
      setStoreSettings(res.data);
      toast.success("Loyalty points rules saved");
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to save loyalty rules");
    } finally {
      setLoyaltySaving(false);
    }
  };

  const handleDelete = async (id) => {
    try {
      await deletePromo(id);
      setPromos((prev) => prev.filter((p) => p.id !== id));
      toast.success("Promo deleted");
    } catch {
      toast.error("Failed to delete promo");
    }
  };

  const formattedActivities = logs
    .map((log) => ({ ...log, formatted: formatActivityEntry(log) }))
    .filter((item) => {
      if (activityFilter === "all" && item.formatted.category === "system") return false;
      if (activityFilter !== "all" && item.formatted.category !== activityFilter) return false;
      const q = activitySearch.trim().toLowerCase();
      if (!q) return true;
      return (
        item.formatted.label.toLowerCase().includes(q) ||
        item.formatted.summary.toLowerCase().includes(q)
      );
    });

  return (
    <div
      className="container-fluid p-4 text-light bg-dark"
      style={{ height: "calc(100vh - 66px)", overflowY: "auto" }}
    >
      <div className="d-flex flex-wrap justify-content-between align-items-center mb-3 gap-2">
        <div>
          <h3 className="mb-0 fw-bold">
            <i className="bi bi-award text-warning me-2"></i>
            Sales, Promotions &amp; Store Activity
          </h3>
        </div>
        <div className="btn-group">
          <button
            className={`btn btn-sm ${activeTab === "promos" ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
            onClick={() => setActiveTab("promos")}
          >
            Promo Codes ({promos.length})
          </button>
          <button
            className={`btn btn-sm ${activeTab === "customers" ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
            onClick={() => setActiveTab("customers")}
          >
            Top Customers ({customers.length})
          </button>
          <button
            className={`btn btn-sm ${activeTab === "audit" ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
            onClick={() => setActiveTab("audit")}
          >
            Store Activity ({formattedActivities.length})
          </button>
        </div>
      </div>

      {/* Total Earned & Business Summary Strip */}
      {earnings && (
        <div className="row g-3 mb-4">
          <div className="col-xl-3 col-sm-6">
            <div className="p-3 rounded-3 bg-secondary bg-opacity-25 border border-warning border-opacity-50 h-100">
              <div className="small text-light text-opacity-75">Total Lifetime Earned</div>
              <div className="fs-4 fw-bold text-warning" title={formatInrExact(earnings.totalRevenue)}>
                {formatInrCompact(earnings.totalRevenue)}
              </div>
              <div className="small text-info">
                {formatInrExact(earnings.totalRevenue, 0)} • {earnings.totalCompletedOrders ?? 0} completed orders
              </div>
            </div>
          </div>
          <div className="col-xl-3 col-sm-6">
            <div className="p-3 rounded-3 bg-secondary bg-opacity-25 border border-secondary h-100">
              <div className="small text-light text-opacity-75">This Month Earned</div>
              <div className="fs-4 fw-bold text-success" title={formatInrExact(earnings.monthSales)}>
                {formatInrCompact(earnings.monthSales)}
              </div>
              <div className="small text-light text-opacity-75">
                {formatInrExact(earnings.monthSales, 0)} • {earnings.monthOrderCount ?? 0} orders this month
              </div>
            </div>
          </div>
          <div className="col-xl-3 col-sm-6">
            <div className="p-3 rounded-3 bg-secondary bg-opacity-25 border border-secondary h-100">
              <div className="small text-light text-opacity-75">Today Earned</div>
              <div className="fs-4 fw-bold text-info" title={formatInrExact(earnings.todaySales)}>
                {formatInrCompact(earnings.todaySales)}
              </div>
              <div
                className="small text-light text-opacity-75"
                title={`Exact avg bill: ${formatInrExact(earnings.averageOrderValue, 0)}`}
              >
                Avg bill: {formatInrCompact(earnings.averageOrderValue)}
              </div>
            </div>
          </div>
          <div className="col-xl-3 col-sm-6">
            <div className="p-3 rounded-3 bg-secondary bg-opacity-25 border border-secondary h-100">
              <div className="small text-light text-opacity-75 mb-1">Payment Channels</div>
              <div
                className="d-flex justify-content-between align-items-baseline gap-2"
                title={`Exact Cash: ${formatInrExact(earnings.cashEarnedTotal, 0)}`}
              >
                <span className="small text-light text-opacity-75">Cash</span>
                <span className="fw-bold text-white">
                  {formatInrCompact(earnings.cashEarnedTotal)}{" "}
                  <small className="fw-normal text-light text-opacity-50">
                    ({formatInrExact(earnings.cashEarnedTotal, 0)})
                  </small>
                </span>
              </div>
              <div
                className="d-flex justify-content-between align-items-baseline gap-2 mt-1"
                title={`Exact UPI: ${formatInrExact(earnings.upiEarnedTotal, 0)}`}
              >
                <span className="small text-light text-opacity-75">UPI</span>
                <span className="fw-bold text-info">
                  {formatInrCompact(earnings.upiEarnedTotal)}{" "}
                  <small className="fw-normal text-light text-opacity-50">
                    ({formatInrExact(earnings.upiEarnedTotal, 0)})
                  </small>
                </span>
              </div>
            </div>
          </div>
        </div>
      )}

      {activeTab === "promos" && (
        <>
          <div className="card bg-secondary bg-opacity-10 border border-warning border-opacity-50 text-light p-3 mb-4">
            <form onSubmit={handleSaveLoyaltyRules}>
              <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
                <div className="d-flex align-items-center gap-2 flex-wrap">
                  <h5 className="mb-0 text-warning">
                    <i className="bi bi-award me-2" aria-hidden="true"></i>
                    Loyalty Points Program
                  </h5>
                  <span
                    className={`badge ${
                      loyaltyDraft.active ? "bg-success" : loyaltyDraft.expired ? "bg-danger" : "bg-secondary"
                    }`}
                  >
                    {loyaltyDraft.active ? "ACTIVE" : loyaltyDraft.expired ? "EXPIRED" : "DISABLED"}
                  </span>
                </div>
                <div className="d-flex align-items-center gap-2">
                  <button
                    type="button"
                    className={`btn btn-sm ${loyaltyDraft.toggledOn ? "btn-outline-danger" : "btn-success"}`}
                    onClick={handleToggleLoyalty}
                    disabled={loyaltySaving}
                  >
                    {loyaltyDraft.toggledOn ? "Disable Loyalty" : "Enable Loyalty"}
                  </button>
                  <button type="submit" className="btn btn-warning btn-sm fw-semibold" disabled={loyaltySaving}>
                    {loyaltySaving ? "Saving..." : "Save Loyalty Rules"}
                  </button>
                </div>
              </div>

              <div className={`row g-2 align-items-end ${loyaltyDraft.toggledOn ? "" : "opacity-50"}`}>
                <div className="col-6 col-md-3">
                  <label className="form-label small text-light text-opacity-75 mb-1">Earn Rate (%)</label>
                  <input
                    type="number"
                    min={0.1}
                    max={50}
                    step="0.1"
                    disabled={!loyaltyDraft.toggledOn}
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    value={loyaltyDraft.earnPercent}
                    onChange={(e) => setLoyaltyDraft((prev) => ({ ...prev, earnPercent: e.target.value }))}
                  />
                </div>
                <div className="col-6 col-md-3">
                  <label className="form-label small text-light text-opacity-75 mb-1">1 Point Value (₹)</label>
                  <input
                    type="number"
                    min={0.1}
                    max={1000}
                    step="0.5"
                    disabled={!loyaltyDraft.toggledOn}
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    value={loyaltyDraft.pointValue}
                    onChange={(e) => setLoyaltyDraft((prev) => ({ ...prev, pointValue: e.target.value }))}
                  />
                </div>
                <div className="col-6 col-md-3">
                  <label className="form-label small text-light text-opacity-75 mb-1">Min Order (₹)</label>
                  <input
                    type="number"
                    min={0}
                    max={1000000}
                    step="10"
                    disabled={!loyaltyDraft.toggledOn}
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    value={loyaltyDraft.minOrderAmount}
                    onChange={(e) => setLoyaltyDraft((prev) => ({ ...prev, minOrderAmount: e.target.value }))}
                  />
                </div>
                <div className="col-6 col-md-3">
                  <label className="form-label small text-light text-opacity-75 mb-1">Valid Until (When Active)</label>
                  <input
                    type="date"
                    disabled={!loyaltyDraft.toggledOn}
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    value={loyaltyDraft.validUntil}
                    onChange={(e) => setLoyaltyDraft((prev) => ({ ...prev, validUntil: e.target.value }))}
                  />
                </div>
              </div>
              <div className="small text-info mt-2">
                {loyaltyDraft.active ? (
                  <>
                    On ₹1,000 bill → earns{" "}
                    <strong>
                      {estimateEarnedLoyaltyPoints(
                        getStoreLoyaltyPolicy({
                          loyaltyEnabled: true,
                          loyaltyEarnPercent: Number(loyaltyDraft.earnPercent),
                          loyaltyPointValue: Number(loyaltyDraft.pointValue),
                          loyaltyMinOrderAmount: Number(loyaltyDraft.minOrderAmount || 0),
                          loyaltyValidUntil: loyaltyDraft.validUntil,
                        }),
                        1000
                      )}{" "}
                      pts
                    </strong>{" "}
                    (1 pt = ₹{Number(loyaltyDraft.pointValue) || 1} discount
                    {Number(loyaltyDraft.minOrderAmount) > 0 ? `, orders ₹${loyaltyDraft.minOrderAmount}+` : ", all orders"}
                    {loyaltyDraft.validUntil ? `, until ${loyaltyDraft.validUntil}` : ""})
                  </>
                ) : (
                  <span className="text-secondary">
                    {loyaltyDraft.expired
                      ? `Expired on ${loyaltyDraft.validUntil}. Clear or extend the date to resume.`
                      : "Loyalty points issuing and redemption are currently paused."}
                  </span>
                )}
              </div>
            </form>
          </div>

          <div className="row g-4">
          <div className="col-lg-4">
            <div className="card bg-secondary bg-opacity-10 text-light border-secondary p-4">
              <h5 className="mb-3">
                <i className="bi bi-tag text-warning me-2"></i>Create Promo Code
              </h5>
              <form onSubmit={handleCreatePromo}>
                <div className="mb-2">
                  <label className="form-label small text-light text-opacity-75">Code</label>
                  <input
                    type="text"
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    placeholder="SAVE10"
                    value={form.code}
                    onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })}
                    required
                  />
                </div>
                <div className="row g-2 mb-2">
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Type</label>
                    <select
                      className="form-select form-select-sm bg-dark text-light border-secondary"
                      value={form.discountType}
                      onChange={(e) => setForm({ ...form, discountType: e.target.value })}
                    >
                      <option value="PERCENTAGE">Percentage (%)</option>
                      <option value="FLAT">Flat (₹)</option>
                    </select>
                  </div>
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Value</label>
                    <input
                      type="number"
                      step="0.01"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={form.discountValue}
                      onChange={(e) => setForm({ ...form, discountValue: e.target.value })}
                      required
                    />
                  </div>
                </div>
                <div className="row g-2 mb-2">
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Min Order (₹)</label>
                    <input
                      type="number"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      value={form.minOrderAmount}
                      onChange={(e) => setForm({ ...form, minOrderAmount: e.target.value })}
                    />
                  </div>
                  <div className="col-6">
                    <label className="form-label small text-light text-opacity-75">Max Cap (₹)</label>
                    <input
                      type="number"
                      className="form-control form-control-sm bg-dark text-light border-secondary"
                      placeholder="Optional"
                      value={form.maxDiscountAmount}
                      onChange={(e) => setForm({ ...form, maxDiscountAmount: e.target.value })}
                    />
                  </div>
                </div>
                <div className="mb-3">
                  <label className="form-label small text-light text-opacity-75">Expiry Date</label>
                  <input
                    type="date"
                    className="form-control form-control-sm bg-dark text-light border-secondary"
                    value={form.expiryDate}
                    onChange={(e) => setForm({ ...form, expiryDate: e.target.value })}
                  />
                </div>
                <button type="submit" className="btn btn-warning btn-sm w-100 fw-semibold">
                  Create Promo
                </button>
              </form>
            </div>
          </div>

          <div className="col-lg-8">
            <div className="table-responsive rounded border border-secondary">
              <table className="table table-dark table-striped table-hover align-middle mb-0">
                <thead>
                  <tr>
                    <th>Code</th>
                    <th>Discount</th>
                    <th>Min Order</th>
                    <th>Expiry</th>
                    <th>Uses</th>
                    <th>Status</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {promos.length === 0 ? (
                    <tr><td colSpan={7} className="text-center text-light text-opacity-75 py-4">No promo codes yet</td></tr>
                  ) : (
                    promos.map((p) => (
                      <tr key={p.id}>
                        <td className="fw-bold text-warning">{p.code}</td>
                        <td>
                          {p.discountType === "PERCENTAGE"
                            ? `${p.discountValue}%`
                            : `₹${p.discountValue}`}
                          {p.maxDiscountAmount ? ` (max ₹${p.maxDiscountAmount})` : ""}
                        </td>
                        <td>₹{p.minOrderAmount || 0}</td>
                        <td>{p.expiryDate || "No expiry"}</td>
                        <td>{p.usageCount || 0}</td>
                        <td>
                          <span className={`badge ${p.active ? "bg-success" : "bg-secondary"}`}>
                            {p.active ? "ACTIVE" : "INACTIVE"}
                          </span>
                        </td>
                        <td className="d-flex gap-1">
                          <button
                            className="btn btn-outline-info btn-sm"
                            onClick={() => handleToggle(p.id)}
                          >
                            {p.active ? "Disable" : "Enable"}
                          </button>
                          <button
                            className="btn btn-outline-danger btn-sm"
                            onClick={() => handleDelete(p.id)}
                          >
                            <i className="bi bi-trash"></i>
                          </button>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
          </div>
        </>
      )}

      {activeTab === "customers" && (
        <div className="table-responsive rounded border border-secondary">
          <table className="table table-dark table-striped align-middle mb-0">
            <thead>
              <tr>
                <th>#</th>
                <th>Customer</th>
                <th>Phone</th>
                <th>Visits</th>
                <th>Total Spent</th>
                <th>Loyalty Points</th>
              </tr>
            </thead>
            <tbody>
              {customers.length === 0 ? (
                <tr><td colSpan={6} className="text-center text-light text-opacity-75 py-4">No customers recorded yet</td></tr>
              ) : (
                customers.map((c, idx) => (
                  <tr key={c.customerId}>
                    <td className="text-warning fw-bold">#{idx + 1}</td>
                    <td className="fw-semibold">{c.name}</td>
                    <td>{c.phoneNumber}</td>
                    <td>{c.visitCount}</td>
                    <td className="text-success fw-bold" title={formatInrExact(c.totalSpent)}>
                      {formatInrCompact(c.totalSpent, 2)}
                    </td>
                    <td><span className="badge bg-warning text-dark">{c.loyaltyPoints} pts</span></td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      )}

      {activeTab === "audit" && (
        <div className="card bg-secondary bg-opacity-10 border-secondary p-3">
          <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-3">
            <div className="btn-group btn-group-sm">
              <button
                className={`btn ${activityFilter === "all" ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
                onClick={() => setActivityFilter("all")}
              >
                All Activity
              </button>
              <button
                className={`btn ${activityFilter === "sales" ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
                onClick={() => setActivityFilter("sales")}
              >
                Sales
              </button>
              <button
                className={`btn ${activityFilter === "inventory" ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
                onClick={() => setActivityFilter("inventory")}
              >
                Products
              </button>
              <button
                className={`btn ${activityFilter === "settings" ? "btn-warning text-dark fw-semibold" : "btn-outline-light"}`}
                onClick={() => setActivityFilter("settings")}
              >
                Promotions
              </button>
            </div>

            <div className="input-group input-group-sm" style={{ maxWidth: "280px" }}>
              <span className="input-group-text bg-dark text-warning border-secondary">
                <i className="bi bi-search"></i>
              </span>
              <input
                type="text"
                className="form-control bg-dark text-light border-secondary"
                placeholder="Search activity..."
                value={activitySearch}
                onChange={(e) => setActivitySearch(e.target.value)}
              />
            </div>
          </div>

          {formattedActivities.length === 0 ? (
            <div className="text-center py-4 text-light text-opacity-75">
              No activity found here yet.
            </div>
          ) : (
            <div className="d-flex flex-column gap-2">
              {formattedActivities.slice(0, 40).map((item) => (
                <div
                  key={item.id}
                  className="d-flex flex-wrap align-items-center justify-content-between gap-2 p-2 px-3 rounded bg-dark border border-secondary"
                >
                  <div className="d-flex align-items-center gap-3">
                    <i className={`bi ${item.formatted.icon} fs-5`}></i>
                    <div>
                      <div className="d-flex align-items-center gap-2">
                        <span className={`badge ${item.formatted.badgeClass}`}>{item.formatted.label}</span>
                      </div>
                      <div className="small text-light mt-1">{item.formatted.summary}</div>
                    </div>
                  </div>
                  <div className="small text-light text-opacity-50 text-nowrap">
                    {new Date(item.createdAt).toLocaleString()}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default ManagePromos;
