import { useContext, useEffect, useRef, useState } from "react";
import toast from "react-hot-toast";
import { QRCodeSVG } from "qrcode.react";
import { AppContext } from "../../context/AppContext";
import { updateStoreSettings } from "../../service/SettingsService";
import { assets } from "../../assets/assets";

const ManageSettings = () => {
  const { storeSettings, setStoreSettings, t } = useContext(AppContext);
  const [logoFile, setLogoFile] = useState(null);
  const [logoPreviewUrl, setLogoPreviewUrl] = useState("");
  const logoPreviewUrlRef = useRef("");
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({
    shopName: storeSettings?.shopName || "Retail POS Store",
    tagline: storeSettings?.tagline || "Smart Billing & Inventory",
    gstin: storeSettings?.gstin || "",
    phone: storeSettings?.phone || "",
    address: storeSettings?.address || "",
    upiVpa: storeSettings?.upiVpa || "retailpos@upi",
    receiptFooter: storeSettings?.receiptFooter || "Thank you for shopping with us!",
  });

  useEffect(() => {
    if (storeSettings) {
      setForm({
        shopName: storeSettings.shopName || "Retail POS Store",
        tagline: storeSettings.tagline || "Smart Billing & Inventory",
        gstin: storeSettings.gstin || "",
        phone: storeSettings.phone || "",
        address: storeSettings.address || "",
        upiVpa: storeSettings.upiVpa || "retailpos@upi",
        receiptFooter: storeSettings.receiptFooter || "Thank you for shopping with us!",
      });
    }
  }, [storeSettings]);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
  };

  const handleLogoChange = (file) => {
    if (logoPreviewUrlRef.current) URL.revokeObjectURL(logoPreviewUrlRef.current);
    logoPreviewUrlRef.current = file ? URL.createObjectURL(file) : "";
    setLogoPreviewUrl(logoPreviewUrlRef.current);
    setLogoFile(file || null);
  };

  useEffect(() => () => {
    if (logoPreviewUrlRef.current) URL.revokeObjectURL(logoPreviewUrlRef.current);
  }, []);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!form.shopName.trim()) {
      toast.error("Shop name is required");
      return;
    }
    if (!form.upiVpa.trim()) {
      toast.error("Store UPI VPA is required");
      return;
    }
    setSaving(true);
    try {
      const fd = new FormData();
      fd.append("settings", JSON.stringify(form));
      if (logoFile) {
        fd.append("file", logoFile);
      }
      const res = await updateStoreSettings(fd);
      setStoreSettings(res.data);
      handleLogoChange(null);
      toast.success("Store settings & shop branding updated");
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to update settings");
    } finally {
      setSaving(false);
    }
  };

  const previewUpiUri = `upi://pay?pa=${encodeURIComponent(form.upiVpa || "retailpos@upi")}&pn=${encodeURIComponent(form.shopName || "Retail POS Store")}&cu=INR`;
  const previewLogo = logoPreviewUrl || storeSettings?.logoUrl || assets.logo;

  return (
    <div
      className="container-fluid py-4 px-3 px-lg-5 bg-dark text-light"
      style={{ height: "calc(100vh - 66px)", overflowY: "auto" }}
    >
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-4 pb-3 border-bottom border-secondary">
        <div>
          <h3 className="mb-0 fw-bold">
            <i className="bi bi-shop text-warning me-2"></i>
            {t("settings_title")}
          </h3>
        </div>
        <div className="small text-light text-opacity-75">
          <i className="bi bi-broadcast text-info me-1"></i>
          Preview updates as you edit; save to apply branding across the POS and receipts.
        </div>
      </div>

      <div className="row g-4">
        {/* Full-width Shop Profile Form */}
        <div className="col-lg-8">
          <div className="card bg-secondary bg-opacity-10 border border-secondary text-light p-4 h-100">
            <form onSubmit={handleSubmit}>
              <div className="d-flex flex-wrap align-items-center justify-content-between gap-3 mb-4 p-3 bg-dark rounded-3 border border-secondary">
                <div className="d-flex align-items-center gap-3">
                  <label htmlFor="shopLogo" style={{ cursor: "pointer" }} className="mb-0 flex-shrink-0">
                    <img
                      src={previewLogo}
                      alt="Shop Logo"
                      width={76}
                      height={76}
                      className="rounded-3 object-fit-cover border border-warning"
                    />
                  </label>
                  <div>
                    <div className="fw-semibold fs-6">Shop Logo / Store Picture</div>
                  </div>
                </div>
                <div>
                  <label htmlFor="shopLogo" className="btn btn-outline-warning btn-sm mb-0 px-3">
                    <i className="bi bi-image me-1"></i>Choose Logo Picture
                  </label>
                  <input
                    id="shopLogo"
                    type="file"
                    accept="image/*"
                    hidden
                    onChange={(e) => handleLogoChange(e.target.files?.[0])}
                  />
                </div>
              </div>

              <div className="row g-3 mb-3">
                <div className="col-md-6">
                  <label className="form-label small text-light text-opacity-75">
                    Shop / Store Name <span className="text-danger">*</span>
                  </label>
                  <input
                    type="text"
                    name="shopName"
                    className="form-control bg-dark text-light border-secondary"
                    value={form.shopName}
                    onChange={handleChange}
                    required
                  />
                </div>
                <div className="col-md-6">
                  <label className="form-label small text-light text-opacity-75">Tagline</label>
                  <input
                    type="text"
                    name="tagline"
                    className="form-control bg-dark text-light border-secondary"
                    value={form.tagline}
                    onChange={handleChange}
                  />
                </div>
              </div>

              <div className="row g-3 mb-3">
                <div className="col-md-6">
                  <label className="form-label small text-light text-opacity-75">GSTIN (Optional)</label>
                  <input
                    type="text"
                    name="gstin"
                    className="form-control bg-dark text-light border-secondary"
                    placeholder="22AAAAA0000A1Z5"
                    value={form.gstin}
                    onChange={handleChange}
                  />
                </div>
                <div className="col-md-6">
                  <label className="form-label small text-light text-opacity-75">Store Phone</label>
                  <input
                    type="text"
                    name="phone"
                    className="form-control bg-dark text-light border-secondary"
                    placeholder="+91 98765 43210"
                    value={form.phone}
                    onChange={handleChange}
                  />
                </div>
              </div>

              <div className="row g-3 mb-3">
                <div className="col-md-6">
                  <label className="form-label small text-light text-opacity-75">
                    Store UPI VPA (for QR Scanner) <span className="text-danger">*</span>
                  </label>
                  <input
                    type="text"
                    name="upiVpa"
                    className="form-control bg-dark text-light border-secondary"
                    placeholder="myshop@upi"
                    value={form.upiVpa}
                    onChange={handleChange}
                    required
                  />
                </div>
                <div className="col-md-6">
                  <label className="form-label small text-light text-opacity-75">Store Address</label>
                  <input
                    type="text"
                    name="address"
                    className="form-control bg-dark text-light border-secondary"
                    placeholder="12 MG Road, Bengaluru"
                    value={form.address}
                    onChange={handleChange}
                  />
                </div>
              </div>

              <div className="mb-4">
                <label className="form-label small text-light text-opacity-75">Invoice Footer Message</label>
                <input
                  type="text"
                  name="receiptFooter"
                  className="form-control bg-dark text-light border-secondary"
                  value={form.receiptFooter}
                  onChange={handleChange}
                />
              </div>

              <button type="submit" className="btn btn-warning btn-lg w-100 fw-semibold" disabled={saving}>
                <i className="bi bi-check2-circle me-2"></i>
                {saving ? "Saving Settings..." : t("settings_save")}
              </button>
            </form>
          </div>
        </div>

        {/* Live Store UPI QR & Receipt Header Preview */}
        <div className="col-lg-4">
          <div className="card bg-secondary bg-opacity-10 border border-secondary text-light p-4 h-100 d-flex flex-column justify-content-between">
            <div>
              <div className="small text-warning fw-bold text-uppercase text-center mb-3">
                {t("settings_qr_preview")}
              </div>
              <div className="bg-dark border border-secondary rounded-3 p-3 text-center mb-3">
                <div className="bg-white p-3 rounded-3 d-inline-block mb-3 shadow-sm">
                  <QRCodeSVG value={previewUpiUri} size={156} level="M" />
                </div>
                <div className="fw-bold fs-5 text-white">{form.shopName || "Retail POS Store"}</div>
                <div className="small text-info mb-1">{form.upiVpa || "retailpos@upi"}</div>
                <div className="small text-light text-opacity-75">
                  Scan via GPay, PhonePe, Paytm, or BHIM
                </div>
              </div>
            </div>

            <div className="bg-dark border border-secondary rounded-3 p-3 small">
              <div className="text-warning fw-semibold mb-2">
                <i className="bi bi-receipt me-1"></i>Live Receipt Header Preview
              </div>
              <div className="d-flex align-items-center gap-2 mb-2">
                <img src={previewLogo} alt="Logo" width={36} height={36} className="rounded object-fit-cover" />
                <div>
                  <div className="fw-bold text-white">{form.shopName || "Retail POS Store"}</div>
                  <div className="text-light text-opacity-75" style={{ fontSize: "0.75rem" }}>
                    {form.tagline || "Smart Retail Billing"}
                  </div>
                </div>
              </div>
              <div className="text-light text-opacity-75" style={{ fontSize: "0.78rem" }}>
                {form.address && <div>{form.address}</div>}
                {form.phone && <div>Tel: {form.phone}</div>}
                {form.gstin && <div>GSTIN: {form.gstin}</div>}
              </div>
              <div className="border-top border-secondary mt-2 pt-2 text-center fst-italic text-warning">
                “{form.receiptFooter || "Thank you for shopping with us!"}”
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

export default ManageSettings;
