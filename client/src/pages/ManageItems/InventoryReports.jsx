import { useContext, useEffect, useState } from "react";
import toast from "react-hot-toast";
import { Link } from "react-router-dom";
import { AppContext } from "../../context/AppContext";
import { fetchInventoryReport } from "../../service/InventoryAdminService";
import { fetchStockMovements } from "../../service/ItemService";

const LOCALES = { en: "en-IN", hi: "hi-IN", mr: "mr-IN", ta: "ta-IN", te: "te-IN", bn: "bn-IN", kn: "kn-IN", gu: "gu-IN" };

const InventoryReports = () => {
  const { t, language } = useContext(AppContext);
  const [days, setDays] = useState(90);
  const [report, setReport] = useState(null);
  const [movements, setMovements] = useState([]);
  const [loading, setLoading] = useState(false);
  const locale = LOCALES[language] || "en-IN";
  const money = (amount) => new Intl.NumberFormat(locale, { style: "currency", currency: "INR" }).format(Number(amount || 0));
  const dateTime = (value) => value ? new Intl.DateTimeFormat(locale, { dateStyle: "short", timeStyle: "short" }).format(new Date(value)) : "—";
  const label = (key, values = {}) => Object.entries(values).reduce((text, [name, value]) => text.replace(`{${name}}`, value), t(key));

  useEffect(() => {
    let active = true;
    setLoading(true);
    fetchInventoryReport(days).then(({ data }) => { if (active) setReport(data); })
      .catch((error) => toast.error(error.response?.data?.message || "Could not load inventory reports"))
      .finally(() => { if (active) setLoading(false); });
    fetchStockMovements(100).then(({ data }) => { if (active) setMovements(data || []); })
      .catch((error) => toast.error(error.response?.data?.message || "Could not load stock movement history"));
    return () => { active = false; };
  }, [days]);

  const table = (title, rows, subtitle) => (
    <section className="card bg-dark border-secondary text-light h-100">
      <div className="card-body">
        <h2 className="h5 mb-1">{t(title)}</h2><p className="small text-secondary">{t(subtitle)}</p>
        {!rows?.length ? <div className="text-secondary py-3">{t("report_no_records")}</div> : (
          <div className="table-responsive"><table className="table table-dark table-sm align-middle mb-0">
            <thead><tr><th>{t("report_product")}</th><th>{t("report_category")}</th><th>{t("report_units")}</th><th>{t("report_stock")}</th><th>{t("report_sales")}</th></tr></thead>
            <tbody>{rows.map((row) => <tr key={row.itemId}><td>{row.itemName}<small className="d-block text-secondary">{row.sku || row.itemId}</small></td><td>{row.categoryName}</td><td>{row.unitsSold}</td><td>{row.currentStock}</td><td>{money(row.revenue)}</td></tr>)}</tbody>
          </table></div>
        )}
      </div>
    </section>
  );

  return <main className="inventory-report-page text-light">
    <div className="d-flex flex-wrap align-items-center justify-content-between gap-3 mb-4">
      <div><Link to="/items" className="btn btn-outline-info btn-sm mb-2"><i className="bi bi-arrow-left me-2" aria-hidden="true" />{t("report_back")}</Link><h1 className="h3 mb-1">{t("report_title")}</h1><p className="text-secondary mb-0">{t("report_subtitle")}</p></div>
      <label className="d-flex align-items-center gap-2">{t("report_period")} <select className="form-select form-select-sm bg-dark text-light border-secondary" value={days} onChange={(e) => setDays(Number(e.target.value))}>{[30, 60, 90, 180, 365].map((period) => <option key={period} value={period}>{label("report_days", { days: period })}</option>)}</select></label>
    </div>
    {loading && <p role="status" className="text-info">{t("report_loading")}</p>}
    {report && <>
      <div className="row g-3 mb-4">{report.categorySales?.length ? report.categorySales.map((category) => <div className="col-sm-6 col-xl-3" key={category.categoryId}><div className="card bg-dark border-secondary text-light h-100"><div className="card-body"><div className="small text-secondary">{t("report_category_sales")}</div><h2 className="h5 mt-2">{category.categoryName}</h2><div>{label("report_units_sold", { count: category.unitsSold })}</div><strong className="text-warning">{money(category.revenue)}</strong></div></div></div>) : <div className="col-12"><div className="alert alert-secondary mb-0">{t("report_no_category_sales")}</div></div>}</div>
      <div className="row g-3"><div className="col-12 col-xl-6">{table("report_fast", report.fastMoving, "report_fast_subtitle")}</div><div className="col-12 col-xl-6">{table("report_slow", report.slowMoving, "report_slow_subtitle")}</div><div className="col-12">{table("report_dead", report.deadStock, "report_dead_subtitle")}</div></div>
      <section className="card bg-dark border-secondary text-light mt-3"><div className="card-body"><h2 className="h5">{t("report_history")}</h2><p className="small text-secondary">{t("report_history_subtitle")}</p>{movements.length ? <div className="table-responsive"><table className="table table-dark table-sm align-middle"><thead><tr><th>{t("report_when")}</th><th>{t("report_product")}</th><th>{t("report_type")}</th><th>{t("report_change")}</th><th>{t("report_before")}</th><th>{t("report_after")}</th><th>{t("report_reference")}</th></tr></thead><tbody>{movements.map((movement) => <tr key={movement.id}><td>{dateTime(movement.createdAt)}</td><td>{movement.itemName}</td><td>{movement.movementType}</td><td className={movement.quantityDelta < 0 ? "text-danger" : "text-success"}>{movement.quantityDelta > 0 ? "+" : ""}{movement.quantityDelta}</td><td>{movement.quantityBefore}</td><td>{movement.quantityAfter}</td><td>{movement.reference || "—"}</td></tr>)}</tbody></table></div> : <p className="text-secondary mb-0">{t("report_no_history")}</p>}</div></section>
    </>}
  </main>;
};

export default InventoryReports;
