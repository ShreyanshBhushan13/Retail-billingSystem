import { useContext, useEffect, useRef, useState } from "react";
import { useLocation } from "react-router-dom";
import toast from "react-hot-toast";
import { QRCodeSVG } from "qrcode.react";
import { AppContext } from "../../context/AppContext";
import { generateStoreRecoveryCode, updateStoreSettings } from "../../service/SettingsService";
import { assets } from "../../assets/assets";
import RecoveryCodeModal from "../../components/RecoveryCodeModal/RecoveryCodeModal";
import { isValidIndianMobile, normalizeIndianMobileInput } from "../../util/indianPhone";
import { getShopTypeLabel, SHOP_TYPES } from "../../util/shopTypes";

const ManageSettings = () => {
  const { storeSettings, setStoreSettings, t } = useContext(AppContext);
  const location = useLocation();
  const [logoFile, setLogoFile] = useState(null);
  const [logoPreviewUrl, setLogoPreviewUrl] = useState("");
  const [removeLogo, setRemoveLogo] = useState(false);
  const [logoModalOpen, setLogoModalOpen] = useState(false);
  const logoPreviewUrlRef = useRef("");
  const logoInputRef = useRef(null);
  const [saving, setSaving] = useState(false);
  const [recoveryCode, setRecoveryCode] = useState("");
  const [generatingRecoveryCode, setGeneratingRecoveryCode] = useState(false);
  const [form, setForm] = useState({
    shopName: storeSettings?.shopName || "HisabKitab Store",
    shopType: storeSettings?.shopType || "GENERAL",
    tagline: storeSettings?.tagline || "Smart Billing. Smarter Business.",
    gstin: storeSettings?.gstin || "",
    phone: normalizeIndianMobileInput(storeSettings?.phone || ""),
    email: storeSettings?.email || "",
    address: storeSettings?.address || "",
    upiVpa: storeSettings?.upiVpa || "retailpos@upi",
    receiptFooter: storeSettings?.receiptFooter || "Thank you for shopping with us!",
    loyaltyEnabled: storeSettings?.loyaltyEnabled !== false,
    loyaltyEarnPercent: storeSettings?.loyaltyEarnPercent ?? 1,
    loyaltyPointValue: storeSettings?.loyaltyPointValue ?? 1,
    loyaltyMinOrderAmount: storeSettings?.loyaltyMinOrderAmount ?? 0,
    loyaltyValidUntil: storeSettings?.loyaltyValidUntil || "",
  });

  useEffect(() => {
    if (storeSettings) {
      setForm({
        shopName: storeSettings.shopName || "HisabKitab Store",
        shopType: storeSettings.shopType || "GENERAL",
        tagline: storeSettings.tagline || "Smart Billing. Smarter Business.",
        gstin: storeSettings.gstin || "",
        phone: normalizeIndianMobileInput(storeSettings.phone || ""),
        email: storeSettings.email || "",
        address: storeSettings.address || "",
        upiVpa: storeSettings.upiVpa || "retailpos@upi",
        receiptFooter: storeSettings.receiptFooter || "Thank you for shopping with us!",
        loyaltyEnabled: storeSettings.loyaltyEnabled !== false,
        loyaltyEarnPercent: storeSettings.loyaltyEarnPercent ?? 1,
        loyaltyPointValue: storeSettings.loyaltyPointValue ?? 1,
        loyaltyMinOrderAmount: storeSettings.loyaltyMinOrderAmount ?? 0,
        loyaltyValidUntil: storeSettings.loyaltyValidUntil || "",
      });
    }
  }, [storeSettings]);

  const handleChange = (e) => {
    const { name, type, value, checked } = e.target;
    setForm((prev) => ({
      ...prev,
      [name]: type === "checkbox" ? checked : name === "phone" ? normalizeIndianMobileInput(value) : value,
    }));
  };

  const handleLogoChange = (file) => {
    if (logoPreviewUrlRef.current) URL.revokeObjectURL(logoPreviewUrlRef.current);
    logoPreviewUrlRef.current = file ? URL.createObjectURL(file) : "";
    setLogoPreviewUrl(logoPreviewUrlRef.current);
    setLogoFile(file || null);
    if (file) {
      setRemoveLogo(false);
    }
  };

  const persistSettings = async ({ fileToUpload = logoFile, shouldRemoveLogo = removeLogo } = {}) => {
    if (
      !form.shopName.trim() ||
      !form.email.trim() ||
      !form.phone.trim() ||
      !isValidIndianMobile(form.phone) ||
      !form.address.trim() ||
      !form.upiVpa.trim()
    ) {
      return false;
    }
    setSaving(true);
    try {
      const fd = new FormData();
      fd.append(
        "settings",
        JSON.stringify({
          ...form,
          ...(shouldRemoveLogo && !fileToUpload ? { logoUrl: "" } : {}),
          loyaltyEnabled: storeSettings?.loyaltyEnabled !== false,
          loyaltyEarnPercent: storeSettings?.loyaltyEarnPercent ?? 1,
          loyaltyPointValue: storeSettings?.loyaltyPointValue ?? 1,
          loyaltyMinOrderAmount: storeSettings?.loyaltyMinOrderAmount ?? 0,
          loyaltyValidUntil: storeSettings?.loyaltyValidUntil || null,
        })
      );
      if (fileToUpload) {
        fd.append("file", fileToUpload);
      }
      const res = await updateStoreSettings(fd);
      setStoreSettings(res.data);
      handleLogoChange(null);
      setRemoveLogo(false);
      toast.success(shouldRemoveLogo ? "Logo reset to general store image" : "Store logo & settings saved");
      return true;
    } catch (error) {
      toast.error(error.response?.data?.message || "Failed to update settings");
      return false;
    } finally {
      setSaving(false);
    }
  };

  const handleRemoveLogo = async () => {
    handleLogoChange(null);
    setRemoveLogo(true);
    setLogoModalOpen(false);
    await persistSettings({ fileToUpload: null, shouldRemoveLogo: true });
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
    if (!form.email.trim()) {
      toast.error("Store email is required for receipts");
      return;
    }
    if (!form.phone.trim()) {
      toast.error("Store phone is required for receipts");
      return;
    }
    if (!isValidIndianMobile(form.phone)) {
      toast.error("Enter a valid 10-digit Indian mobile number starting with 6, 7, 8, or 9");
      return;
    }
    if (!form.address.trim()) {
      toast.error("Store address is required for receipts");
      return;
    }
    if (!form.upiVpa.trim()) {
      toast.error("Store UPI VPA is required");
      return;
    }
    await persistSettings();
  };

  const handleGenerateRecoveryCode = async () => {
    setGeneratingRecoveryCode(true);
    try {
      const response = await generateStoreRecoveryCode();
      setRecoveryCode(response.data.recoveryCode);
      setStoreSettings((current) => ({ ...current, recoveryCodeConfigured: true }));
    } catch (error) {
      toast.error(error.response?.data?.message || "Could not generate a Store Recovery Code");
    } finally {
      setGeneratingRecoveryCode(false);
    }
  };

  useEffect(() => {
    if (location.hash === "#store-recovery-section") {
      document.getElementById("store-recovery-section")?.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  }, [location.hash]);

  const previewUpiUri = `upi://pay?pa=${encodeURIComponent(form.upiVpa || "retailpos@upi")}&pn=${encodeURIComponent(form.shopName || "Retail POS Store")}&cu=INR`;
  const previewLogo = removeLogo ? assets.logo : logoPreviewUrl || storeSettings?.logoUrl || assets.logo;
  const hasCustomLogo = !removeLogo && Boolean(logoPreviewUrl || storeSettings?.logoUrl);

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
        {storeSettings?.storeCode && (
          <div className="d-flex align-items-center gap-2 flex-wrap">
            <span className="badge bg-info text-dark fs-6 px-3 py-2">
              {getShopTypeLabel(form.shopType)}
            </span>
            <span className="badge bg-dark border border-warning text-warning fs-6 px-3 py-2">
              Store Code: {storeSettings.storeCode}
            </span>
          </div>
        )}
      </div>

      <div className="row g-4">
        {/* Full-width Shop Profile Form */}
        <div className="col-lg-8">
          <div className="card bg-secondary bg-opacity-10 border border-secondary text-light p-4 h-100">
            <form onSubmit={handleSubmit}>
              <div className="d-flex flex-wrap align-items-center justify-content-between gap-3 mb-4 p-3 bg-dark rounded-3 border border-secondary">
                <div className="d-flex align-items-center gap-3">
                  <button
                    type="button"
                    onClick={() => setLogoModalOpen(true)}
                    className="btn p-0 border-0 bg-transparent flex-shrink-0"
                    title="Change or remove shop logo"
                  >
                    <img
                      src={previewLogo}
                      alt="Shop Logo"
                      width={76}
                      height={76}
                      className="rounded-3 object-fit-cover border border-warning"
                    />
                  </button>
                  <div>
                    <div className="fw-semibold fs-6">Shop Logo / Store Picture</div>
                    <div className="small text-secondary">
                      {logoFile
                        ? `Selected: ${logoFile.name} — click Save Settings below`
                        : removeLogo
                          ? "Using general store image — click Save Settings below"
                          : hasCustomLogo
                            ? "Custom shop logo active"
                            : "Using general store image"}
                    </div>
                  </div>
                </div>
                <div>
                  <button
                    type="button"
                    className="btn btn-outline-warning btn-sm px-3"
                    onClick={() => setLogoModalOpen(true)}
                  >
                    <i className="bi bi-image me-1"></i>Change / Remove Logo
                  </button>
                  <input
                    ref={logoInputRef}
                    id="shopLogo"
                    type="file"
                    accept="image/*"
                    hidden
                    onChange={async (e) => {
                      const file = e.target.files?.[0];
                      if (file) {
                        handleLogoChange(file);
                        setLogoModalOpen(false);
                        const saved = await persistSettings({ fileToUpload: file, shouldRemoveLogo: false });
                        if (!saved) {
                          toast("Logo selected — fill required store fields and click Save Settings");
                        }
                      }
                      e.target.value = "";
                    }}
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
                    maxLength={120}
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
                  <label className="form-label small text-light text-opacity-75">
                    Store Email <span className="text-danger">*</span>
                  </label>
                  <input
                    type="email"
                    name="email"
                    maxLength={190}
                    className="form-control bg-dark text-light border-secondary"
                    placeholder="hello@yourstore.com"
                    value={form.email}
                    onChange={handleChange}
                    required
                  />
                </div>
                <div className="col-md-6">
                  <label className="form-label small text-light text-opacity-75">Shop Type</label>
                  <select
                    name="shopType"
                    className="form-select bg-dark text-light border-secondary"
                    value={form.shopType}
                    onChange={handleChange}
                  >
                    {SHOP_TYPES.map((st) => (
                      <option key={st.value} value={st.value}>
                        {st.label}
                      </option>
                    ))}
                  </select>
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
                  <label className="form-label small text-light text-opacity-75">
                    Store Phone <span className="text-danger">*</span>
                  </label>
                  <input
                    type="tel"
                    inputMode="numeric"
                    pattern="[6-9][0-9]{9}"
                    maxLength={10}
                    title="Enter a 10-digit Indian mobile number starting with 6, 7, 8, or 9"
                    name="phone"
                    className="form-control bg-dark text-light border-secondary"
                    placeholder="9876543210"
                    value={form.phone}
                    onChange={handleChange}
                    required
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
                  <label className="form-label small text-light text-opacity-75">
                    Store Address <span className="text-danger">*</span>
                  </label>
                  <input
                    type="text"
                    name="address"
                    className="form-control bg-dark text-light border-secondary"
                    placeholder="12 MG Road, Bengaluru"
                    value={form.address}
                    onChange={handleChange}
                    required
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

        {/* Store Recovery Code + Live Store UPI QR & Receipt Header Preview */}
        <div className="col-lg-4 d-flex flex-column gap-3">
          <section id="store-recovery-section" className="card bg-secondary bg-opacity-10 border border-warning text-light p-3">
            <div className="d-flex align-items-start justify-content-between gap-2 mb-2">
              <h2 className="h6 mb-0 text-warning">
                <i className="bi bi-shield-lock me-2" aria-hidden="true" />
                Store Recovery Code
              </h2>
              <span className={`badge ${storeSettings?.recoveryCodeConfigured ? "bg-success" : "bg-warning text-dark"}`}>
                {storeSettings?.recoveryCodeConfigured ? "Configured" : "Not set"}
              </span>
            </div>
            <p className="small text-light text-opacity-75 mb-3">
              Offline backup key to reset your Store Admin password from the Sign In page if forgotten.
            </p>
            <button
              type="button"
              className="btn btn-warning btn-sm w-100 fw-semibold"
              onClick={handleGenerateRecoveryCode}
              disabled={generatingRecoveryCode}
            >
              {generatingRecoveryCode
                ? "Generating…"
                : storeSettings?.recoveryCodeConfigured
                  ? "Regenerate Recovery Code"
                  : "Generate Store Recovery Code"}
            </button>
          </section>

          <div className="card bg-secondary bg-opacity-10 border border-secondary text-light p-4 flex-grow-1 d-flex flex-column justify-content-between">
            <div>
              <div className="small text-warning fw-bold text-uppercase text-center mb-3">
                {t("settings_qr_preview")}
              </div>
              <div className="bg-dark border border-secondary rounded-3 p-3 text-center mb-3">
                <div className="bg-white p-3 rounded-3 d-inline-block mb-3 shadow-sm">
                  <QRCodeSVG value={previewUpiUri} size={156} level="M" />
                </div>
                <div className="fw-bold fs-5 text-white">{form.shopName || "HisabKitab Store"}</div>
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
                  <div className="fw-bold text-white">{form.shopName || "HisabKitab Store"}</div>
                  <div className="text-light text-opacity-75" style={{ fontSize: "0.75rem" }}>
                    {form.tagline || "Smart Billing. Smarter Business."}
                  </div>
                </div>
              </div>
              <div className="text-light text-opacity-75" style={{ fontSize: "0.78rem" }}>
                <div>{form.address || "Store address (required)"}</div>
                <div>Tel: {form.phone || "Store phone (required)"}</div>
                <div>{form.email || "Store email (required)"}</div>
                {form.gstin && <div>GSTIN: {form.gstin}</div>}
              </div>
              <div className="border-top border-secondary mt-2 pt-2 text-center fst-italic text-warning">
                “{form.receiptFooter || "Thank you for shopping with us!"}”
              </div>
            </div>
          </div>
        </div>
      </div>
      <RecoveryCodeModal
        code={recoveryCode}
        accountLabel={form.shopName || storeSettings?.storeCode || ""}
        title="Save this new recovery code"
        subtitle="This replaces any previous backup code. It is shown only once; copy or download it somewhere private."
        titleId="settings-recovery-title"
        onConfirm={() => setRecoveryCode("")}
      />
      {logoModalOpen && (
        <div
          className="position-fixed top-0 start-0 w-100 h-100 d-flex align-items-center justify-content-center p-3"
          style={{ zIndex: 2000, background: "rgba(0,0,0,.72)" }}
          role="presentation"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) setLogoModalOpen(false);
          }}
        >
          <section
            className="card bg-dark text-light border-warning shadow-lg w-100"
            style={{ maxWidth: 420 }}
            role="dialog"
            aria-modal="true"
            aria-labelledby="logo-picker-title"
          >
            <div className="card-body p-4">
              <div className="d-flex justify-content-between align-items-center mb-3">
                <h2 id="logo-picker-title" className="h5 mb-0 text-warning">
                  <i className="bi bi-shop me-2" aria-hidden="true" />Shop Logo
                </h2>
                <button
                  type="button"
                  className="btn-close btn-close-white"
                  aria-label="Close"
                  onClick={() => setLogoModalOpen(false)}
                />
              </div>
              <div className="text-center mb-3">
                <img
                  src={previewLogo}
                  alt="Shop logo preview"
                  width={92}
                  height={92}
                  className="rounded-3 object-fit-cover border border-secondary"
                />
              </div>
              <div className="d-grid gap-2">
                <button
                  type="button"
                  className="btn btn-warning fw-semibold"
                  onClick={() => logoInputRef.current?.click()}
                >
                  <i className="bi bi-folder2-open me-2" aria-hidden="true" />
                  Browse PC for Logo
                </button>
                <button
                  type="button"
                  className="btn btn-outline-danger"
                  onClick={handleRemoveLogo}
                >
                  <i className="bi bi-trash me-2" aria-hidden="true" />
                  Remove Logo (Use General Image)
                </button>
              </div>
            </div>
          </section>
        </div>
      )}
    </div>
  );
};

export default ManageSettings;
