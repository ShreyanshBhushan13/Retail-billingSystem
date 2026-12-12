import { useContext, useState } from "react";
import { assets } from "../../assets/assets";
import { AppContext } from "../../context/AppContext";
import toast from "react-hot-toast";
import { addItem, aiAutofillItem, bulkImportItemsCsv } from "../../service/ItemService";

const base64ImageToFile = (base64, mimeType) => {
  const binary = window.atob(base64);
  const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
  const extension = mimeType?.includes("jpeg") ? "jpg" : "png";
  return new File([bytes], `ai-product-${Date.now()}.${extension}`, {
    type: mimeType || "image/png",
  });
};

const ItemForm = () => {
  const { categories, setItemsData, itemsData, setCategories, refreshCatalog, languageMeta } = useContext(AppContext);
  const [image, setImage] = useState(null);
  const [imagePreview, setImagePreview] = useState("");
  const [loading, setLoading] = useState(false);
  const [aiLoading, setAiLoading] = useState(false);
  const [csvLoading, setCsvLoading] = useState(false);
  const [showNameSuggestions, setShowNameSuggestions] = useState(false);
  const [showAdvanced, setShowAdvanced] = useState(false);
  const [data, setData] = useState({
    name: "",
    description: "",
    price: "",
    purchaseCost: "",
    categoryId: "",
    sku: "",
    hsnCode: "",
    batchNumber: "",
    expiryDate: "",
    baseUnit: "pcs",
    packUnit: "",
    unitsPerPack: 1,
    skuSuggestedByAi: false,
    stockQuantity: 20,
    lowStockThreshold: 5,
    gstRate: 5,
  });

  const onchangeHandler = (e) => {
    const { name, value } = e.target;
    setData((prev) => ({
      ...prev,
      [name]: value,
      ...(name === "sku" ? { skuSuggestedByAi: false } : {}),
    }));
  };

  const selectedCategory = categories.find((category) => category.categoryId === data.categoryId);
  const nameQuery = data.name.trim().toLowerCase();
  const nameSuggestions = itemsData
    .filter((item) => !selectedCategory || !item.categoryId || item.categoryId === selectedCategory.categoryId)
    .map((item) => ({ name: item.name, categoryId: item.categoryId, categoryName: item.categoryName || selectedCategory?.name }))
    .filter((item, index, all) => {
      const normalizedName = item.name?.trim().toLowerCase();
      return normalizedName && all.findIndex((candidate) => candidate.name?.trim().toLowerCase() === normalizedName) === index;
    })
    .filter((item) => !nameQuery || item.name.toLowerCase().includes(nameQuery))
    .slice(0, 20);

  const selectNameSuggestion = (suggestion) => {
    setData((prev) => ({
      ...prev,
      name: suggestion.name,
      ...(suggestion.categoryId ? { categoryId: suggestion.categoryId } : {}),
    }));
    setShowNameSuggestions(false);
  };

  const updateProductImage = (file) => {
    setImage(file || null);
    if (!file) {
      setImagePreview("");
      return;
    }
    const reader = new FileReader();
    reader.onload = () => setImagePreview(String(reader.result || ""));
    reader.readAsDataURL(file);
  };

  const handleAiAutofill = async () => {
    if (!image && !data.name.trim()) {
      toast.error("Enter an item name or pick a photo to get a GST suggestion");
      return;
    }
    setAiLoading(true);
    try {
      const res = await aiAutofillItem(
        image,
        data.name,
        selectedCategory?.name || "",
        languageMeta?.aiName || "English"
      );
      const ai = res.data;
      const parsedGst =
        ai.suggestedGstRate !== undefined && ai.suggestedGstRate !== null
          ? parseInt(String(ai.suggestedGstRate).replace(/[^0-9]/g, ""), 10)
          : NaN;

      const validGstRate = [0, 5, 12, 18, 28].includes(parsedGst);
      const suggestedSku = String(ai.suggestedSku || "").trim().toUpperCase();
      const suggestedDescription = String(ai.suggestedDescription || "").trim();
      const generatedImage = ai.generatedImageBase64 && ai.generatedImageMimeType
        ? base64ImageToFile(ai.generatedImageBase64, ai.generatedImageMimeType)
        : null;
      if (generatedImage) updateProductImage(generatedImage);
      setData((prev) => {
        const useAiSku = !prev.sku?.trim() && Boolean(suggestedSku);
        const useAiDescription = !prev.description?.trim() && Boolean(suggestedDescription);
        return {
          ...prev,
          gstRate: validGstRate ? parsedGst : prev.gstRate,
          sku: useAiSku ? suggestedSku : prev.sku,
          skuSuggestedByAi: useAiSku || prev.skuSuggestedByAi,
          description: useAiDescription ? suggestedDescription : prev.description,
        };
      });
      if (validGstRate || suggestedSku || suggestedDescription) {
        toast.success("Product suggestions ready");
      }
    } catch (error) {
      const serverMsg = error.response?.data?.message;
      if (!image) {
        toast.error(serverMsg || "AI suggestions are unavailable. Saving will try an AI image, then a general image if needed.");
      } else {
        toast.error(serverMsg || "AI suggestions are unavailable. Your selected photo is still ready to save.");
      }
    } finally {
      setAiLoading(false);
    }
  };

  const onSubmitHandler = async (e) => {
    e.preventDefault();
    if (!data.name.trim()) {
      toast.error("Please enter an item name");
      return;
    }
    if (!data.categoryId) {
      toast.error("Please select a category");
      return;
    }
    if (!data.price || Number(data.price) <= 0) {
      toast.error("Please enter a valid price greater than 0");
      return;
    }
    setLoading(true);
    const aiWillCreatePhoto = !image;

    const payload = {
      ...data,
      price: Number(data.price),
      purchaseCost: data.purchaseCost === "" ? null : Number(data.purchaseCost),
      expiryDate: data.expiryDate ? data.expiryDate : null,
      unitsPerPack: Math.max(1, Number(data.unitsPerPack) || 1),
      stockQuantity: Number(data.stockQuantity),
      lowStockThreshold: Number(data.lowStockThreshold),
      gstRate: Number(data.gstRate),
    };

    const formData = new FormData();
    formData.append("item", JSON.stringify(payload));
    if (image) {
      formData.append("file", image);
    }

    try {
      const response = await addItem(formData);
      if (response.status === 201 || response.status === 200) {
        setItemsData([...itemsData, response.data]);
        setCategories((prev) =>
          prev.map((cat) =>
            cat.categoryId === data.categoryId ? { ...cat, items: (cat.items || 0) + 1 } : cat
          )
        );
        const usedGenericImage = response.data.imgUrl?.includes("/auto-product-generic.svg");
        const hasSavedImage = Boolean(response.data.imgUrl);
        toast.success(aiWillCreatePhoto && usedGenericImage
          ? "Item added with a general product image"
          : aiWillCreatePhoto && hasSavedImage
            ? "Item added with an AI-generated photo"
            : "Item added");
        setData({
          name: "",
          description: "",
          price: "",
          purchaseCost: "",
          categoryId: "",
          sku: "",
          hsnCode: "",
          batchNumber: "",
          expiryDate: "",
          baseUnit: "pcs",
          packUnit: "",
          unitsPerPack: 1,
          skuSuggestedByAi: false,
          stockQuantity: 20,
          lowStockThreshold: 5,
          gstRate: 5,
        });
        updateProductImage(null);
      } else {
        toast.error("Unable to add item");
      }
    } catch (error) {
      console.error(error);
      toast.error(error.response?.data?.message || "Unable to add item");
    } finally {
      setLoading(false);
    }
  };

  const handleDownloadSampleCsv = () => {
    const columns = "name,description,price,categoryName,stockQuantity,lowStockThreshold,sku,gstRate,purchaseCost\n";
    const blob = new Blob([columns], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "item_import_template.csv";
    link.click();
    URL.revokeObjectURL(url);
  };

  const handleCsvUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setCsvLoading(true);
    try {
      const res = await bulkImportItemsCsv(file);
      const { importedCount, skippedCount, errors } = res.data;
      toast.success(`Imported ${importedCount} item(s), skipped ${skippedCount}`);
      if (errors && errors.length > 0) {
        console.warn("CSV import warnings:", errors);
      }
      await refreshCatalog();
    } catch (error) {
      toast.error(error.response?.data?.message || "CSV import failed");
    } finally {
      setCsvLoading(false);
      e.target.value = "";
    }
  };

  return (
    <div className="item-form-container" style={{ height: "100%", overflowY: "auto", overflowX: "hidden" }}>
      <div className="mx-2 mt-1">
        <div className="row">
          <div className="card col-md-12 form-container">
            <div className="card-body">
              <form onSubmit={onSubmitHandler} noValidate>
                <div className="d-flex flex-wrap align-items-center justify-content-between gap-2 mb-2">
                  <div className="d-flex align-items-center gap-2">
                    <label htmlFor="image" className="form-label mb-0" style={{ cursor: "pointer" }}>
                      <img src={imagePreview || assets.upload} alt={image ? "Selected product image" : "Add product image"} width={46} height={46} className="rounded object-fit-cover" />
                    </label>
                    <input
                      type="file"
                      name="image"
                      id="image"
                      accept="image/*"
                      hidden
                      onChange={(e) => updateProductImage(e.target.files?.[0])}
                    />
                    <div>
                      <div className="small fw-semibold">Product image</div>
                    </div>
                  </div>

                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={handleAiAutofill}
                    disabled={aiLoading}
                    title="Fill the GST rate, internal barcode, and product image with AI"
                  >
                    <i className="bi bi-stars me-1"></i>
                    {aiLoading ? "Preparing..." : "AI fill details & make image"}
                  </button>
                </div>

                <div className="mb-2 position-relative">
                  <label htmlFor="name" className="form-label mb-1">
                    Name <span className="text-danger">*</span>
                  </label>
                  <input
                    type="text"
                    name="name"
                    id="name"
                    className="form-control form-control-sm"
                    placeholder="Search existing items or enter a new name"
                    onChange={onchangeHandler}
                    onFocus={() => setShowNameSuggestions(true)}
                    onBlur={() => setTimeout(() => setShowNameSuggestions(false), 150)}
                    onKeyDown={(e) => {
                      if (e.key === "Escape") setShowNameSuggestions(false);
                      if (e.key === "ArrowDown" && nameSuggestions.length) {
                        e.preventDefault();
                        document.getElementById("item-name-suggestion-0")?.focus();
                      }
                    }}
                    autoComplete="off"
                    value={data.name}
                  />
                  {showNameSuggestions && (
                    <div
                      className="list-group position-absolute w-100 shadow"
                      style={{ zIndex: 20, maxHeight: 220, overflowY: "auto" }}
                      role="listbox"
                      aria-label="Item name suggestions"
                    >
                      <div className="list-group-item small text-muted py-1">
                        {nameQuery ? "Items in your catalog" : "Recent catalog items"}
                      </div>
                      {nameSuggestions.length ? nameSuggestions.map((suggestion, index) => (
                        <button
                          type="button"
                          id={`item-name-suggestion-${index}`}
                          key={`${suggestion.name}-${suggestion.categoryId || suggestion.categoryName}`}
                          className="list-group-item list-group-item-action d-flex justify-content-between align-items-center py-2"
                          onMouseDown={(e) => e.preventDefault()}
                          onClick={() => selectNameSuggestion(suggestion)}
                          role="option"
                          aria-selected="false"
                        >
                          <span>{suggestion.name}</span>
                          <small className="text-muted ms-2">{suggestion.categoryName}</small>
                        </button>
                      )) : (
                        <div className="list-group-item small text-muted">No catalog matches. You can enter a new item name.</div>
                      )}
                    </div>
                  )}
                </div>

                <div className="row g-2 mb-2">
                  <div className="col-12 col-sm-6">
                    <label htmlFor="category" className="form-label mb-1">
                      Category <span className="text-danger">*</span>
                    </label>
                    <select
                      name="categoryId"
                      id="category"
                      className="form-control form-control-sm"
                      onChange={onchangeHandler}
                      value={data.categoryId}
                    >
                      <option value="">--SELECT CATEGORY--</option>
                      {categories.map((category) => (
                        <option key={category.categoryId} value={category.categoryId}>
                          {category.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div className="col-6 col-sm-3">
                    <label htmlFor="price" className="form-label mb-1">
                      Price (₹) <span className="text-danger">*</span>
                    </label>
                    <input
                      type="number"
                      step="0.01"
                      name="price"
                      id="price"
                      className="form-control form-control-sm"
                      placeholder="200.00"
                      onChange={onchangeHandler}
                      value={data.price}
                    />
                  </div>
                  <div className="col-6 col-sm-3">
                    <label htmlFor="gstRate" className="form-label mb-1">GST Rate</label>
                    <select
                      name="gstRate"
                      id="gstRate"
                      className="form-control form-control-sm"
                      onChange={onchangeHandler}
                      value={data.gstRate}
                    >
                      <option value={0}>0% (Exempt)</option>
                      <option value={5}>5% GST</option>
                      <option value={12}>12% GST</option>
                      <option value={18}>18% GST</option>
                      <option value={28}>28% GST</option>
                    </select>
                  </div>
                </div>

                <div className="row g-2 mb-2">
                  <div className="col-4">
                    <label htmlFor="stockQuantity" className="form-label mb-1">Initial Stock</label>
                    <input
                      type="number"
                      min="0"
                      name="stockQuantity"
                      id="stockQuantity"
                      className="form-control form-control-sm"
                      onChange={onchangeHandler}
                      value={data.stockQuantity}
                    />
                  </div>
                  <div className="col-4">
                    <label htmlFor="lowStockThreshold" className="form-label mb-1">Low Stock Alert</label>
                    <input
                      type="number"
                      min="0"
                      name="lowStockThreshold"
                      id="lowStockThreshold"
                      className="form-control form-control-sm"
                      onChange={onchangeHandler}
                      value={data.lowStockThreshold}
                    />
                  </div>
                  <div className="col-4">
                    <label htmlFor="purchaseCost" className="form-label mb-1">Cost Price (₹)</label>
                    <input
                      type="number"
                      step="0.01"
                      min="0"
                      name="purchaseCost"
                      id="purchaseCost"
                      className="form-control form-control-sm"
                      placeholder="Optional"
                      onChange={onchangeHandler}
                      value={data.purchaseCost}
                    />
                  </div>
                </div>

                <div className="mb-2">
                  <button
                    type="button"
                    className="btn btn-outline-secondary btn-sm w-100 d-flex justify-content-between align-items-center text-dark bg-light border-secondary-subtle"
                    onClick={() => setShowAdvanced((prev) => !prev)}
                  >
                    <span className="small fw-semibold">
                      <i className={`bi ${showAdvanced ? "bi-chevron-up" : "bi-sliders2"} me-1`}></i>
                      More Details (SKU, HSN, Batch, Expiry, Pack Units)
                    </span>
                    <span className="badge text-bg-light border text-secondary">
                      {data.sku || data.hsnCode || data.batchNumber || data.expiryDate || data.packUnit
                        ? "Configured"
                        : "Optional"}
                    </span>
                  </button>

                  {showAdvanced && (
                    <div className="p-2 mt-2 rounded border bg-light bg-opacity-50">
                      <div className="row g-2 mb-2">
                        <div className="col-12 col-sm-4">
                          <label htmlFor="sku" className="form-label mb-1 small">SKU / Barcode</label>
                          <input
                            type="text"
                            name="sku"
                            id="sku"
                            className="form-control form-control-sm"
                            placeholder="Auto / Optional"
                            onChange={onchangeHandler}
                            value={data.sku}
                          />
                        </div>
                        <div className="col-6 col-sm-4">
                          <label htmlFor="hsnCode" className="form-label mb-1 small">HSN / SAC</label>
                          <input
                            type="text"
                            name="hsnCode"
                            id="hsnCode"
                            maxLength={16}
                            className="form-control form-control-sm"
                            placeholder="e.g. 8418"
                            onChange={onchangeHandler}
                            value={data.hsnCode}
                          />
                        </div>
                        <div className="col-6 col-sm-4">
                          <label htmlFor="batchNumber" className="form-label mb-1 small">Batch No.</label>
                          <input
                            type="text"
                            name="batchNumber"
                            id="batchNumber"
                            maxLength={64}
                            className="form-control form-control-sm"
                            placeholder="Optional"
                            onChange={onchangeHandler}
                            value={data.batchNumber}
                          />
                        </div>
                      </div>
                      <div className="row g-2">
                        <div className="col-6 col-sm-4">
                          <label htmlFor="expiryDate" className="form-label mb-1 small">Expiry Date</label>
                          <input
                            type="date"
                            name="expiryDate"
                            id="expiryDate"
                            className="form-control form-control-sm"
                            onChange={onchangeHandler}
                            value={data.expiryDate}
                          />
                        </div>
                        <div className="col-6 col-sm-3">
                          <label htmlFor="baseUnit" className="form-label mb-1 small">Sell Unit</label>
                          <input
                            type="text"
                            name="baseUnit"
                            id="baseUnit"
                            maxLength={24}
                            className="form-control form-control-sm"
                            placeholder="pcs"
                            onChange={onchangeHandler}
                            value={data.baseUnit}
                          />
                        </div>
                        <div className="col-6 col-sm-3">
                          <label htmlFor="packUnit" className="form-label mb-1 small">Pack Unit</label>
                          <input
                            type="text"
                            name="packUnit"
                            id="packUnit"
                            maxLength={24}
                            className="form-control form-control-sm"
                            placeholder="Box"
                            onChange={onchangeHandler}
                            value={data.packUnit}
                          />
                        </div>
                        <div className="col-6 col-sm-2">
                          <label htmlFor="unitsPerPack" className="form-label mb-1 small">Units/Pack</label>
                          <input
                            type="number"
                            name="unitsPerPack"
                            id="unitsPerPack"
                            min="1"
                            className="form-control form-control-sm"
                            onChange={onchangeHandler}
                            value={data.unitsPerPack}
                          />
                        </div>
                      </div>
                    </div>
                  )}
                </div>

                <div className="mb-2">
                  <label htmlFor="description" className="form-label mb-1">Description</label>
                  <textarea
                    rows="2"
                    name="description"
                    id="description"
                    className="form-control form-control-sm"
                    placeholder="Short product description..."
                    onChange={onchangeHandler}
                    value={data.description}
                  ></textarea>
                </div>

                <button type="submit" className="btn btn-warning w-100 fw-semibold" disabled={loading}>
                  {loading ? "Saving item..." : "Save Item"}
                </button>
              </form>

              <hr className="my-2" />

              <div className="d-flex flex-wrap align-items-center justify-content-between gap-2">
                <span className="small fw-semibold">Bulk Import CSV:</span>
                <div className="d-flex gap-2">
                  <button
                    type="button"
                    className="btn btn-outline-secondary btn-sm"
                    onClick={handleDownloadSampleCsv}
                  >
                    <i className="bi bi-download me-1"></i>CSV template
                  </button>
                  <label className="btn btn-outline-success btn-sm mb-0">
                    <i className="bi bi-file-earmark-spreadsheet me-1"></i>
                    {csvLoading ? "Importing..." : "Upload CSV"}
                    <input
                      type="file"
                      accept=".csv"
                      hidden
                      onChange={handleCsvUpload}
                      disabled={csvLoading}
                    />
                  </label>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

export default ItemForm;
