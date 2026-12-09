import { useContext, useEffect, useRef, useState } from "react";
import "./Explore.css";
import { AppContext } from "../../context/AppContext";
import DisplayCategory from "../../components/DisplayCategory/DisplayCategory";
import DisplayItems from "../../components/DisplayItems/DisplayItems";
import CustomerForm from "../../components/CustomerForm/CustomerForm";
import CardItems from "../../components/CardItems/CardItems";
import CardSummary from "../../components/CardSummary/CardSummary";
import { findItemBySku } from "../../service/ItemService";
import { parseVoiceCart } from "../../service/AiService";
import toast from "react-hot-toast";

const Explore = () => {
  const { categories, itemsData, addToCart, addItemsToCart, parkedBills, resumeParkedBill, discardParkedBill, t, languageMeta } =
    useContext(AppContext);
  const [selectedCategory, setSelectedCategory] = useState("");
  const [searchText, setSearchText] = useState("");
  const [skuInput, setSkuInput] = useState("");
  const [categoryHeight, setCategoryHeight] = useState(215);
  const [isDraggingSplit, setIsDraggingSplit] = useState(false);
  const leftColRef = useRef(null);
  const skuRef = useRef(null);
  const voiceRecognitionRef = useRef(null);
  const [voiceListening, setVoiceListening] = useState(false);
  const [voiceLoading, setVoiceLoading] = useState(false);
  const [voiceDraft, setVoiceDraft] = useState([]);

  const [customerName, setCustomerName] = useState("");
  const [mobileNumber, setMobileNumber] = useState("");
  const [loyaltyCustomer, setLoyaltyCustomer] = useState(null);
  const [redeemPoints, setRedeemPoints] = useState(0);

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === "F2") {
        e.preventDefault();
        skuRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  useEffect(() => () => voiceRecognitionRef.current?.stop(), []);

  const startVoiceOrder = () => {
    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      toast.error("Voice input is not supported in this browser. Use Chrome or enter a SKU.");
      return;
    }
    const recognition = new SpeechRecognition();
    recognition.lang = languageMeta?.speechLocale || "en-IN";
    recognition.interimResults = false;
    recognition.maxAlternatives = 1;
    recognition.onstart = () => setVoiceListening(true);
    recognition.onerror = () => {
      setVoiceListening(false);
      toast.error("Could not hear the order. Please try again.");
    };
    recognition.onend = () => setVoiceListening(false);
    recognition.onresult = async (event) => {
      const transcript = event.results?.[0]?.[0]?.transcript?.trim();
      if (!transcript) return;
      setVoiceLoading(true);
      try {
        const response = await parseVoiceCart(transcript, languageMeta?.aiName || "English");
        const lines = response.data?.lines || [];
        setVoiceDraft(lines);
        if (lines.length === 0) toast.error(`No catalog items matched: “${transcript}”`);
      } catch (error) {
        toast.error(error.response?.data?.message || "Could not interpret the spoken order");
      } finally {
        setVoiceLoading(false);
      }
    };
    voiceRecognitionRef.current = recognition;
    recognition.start();
  };

  const confirmVoiceOrder = () => {
    if (!voiceDraft.length || voiceDraft.some((line) => !line.itemId)) {
      toast.error("Review or remove unmatched voice items first");
      return;
    }
    if (addItemsToCart(voiceDraft)) {
      toast.success("Confirmed items added to the cart");
      setVoiceDraft([]);
    }
  };

  useEffect(() => {
    if (!isDraggingSplit) return undefined;
    const handleMove = (clientY) => {
      if (!leftColRef.current) return;
      const rect = leftColRef.current.getBoundingClientRect();
      const nextHeight = clientY - rect.top - 58;
      const clamped = Math.max(96, Math.min(rect.height - 150, nextHeight));
      setCategoryHeight(clamped);
    };
    const onMouseMove = (e) => handleMove(e.clientY);
    const onTouchMove = (e) => {
      if (e.touches?.[0]) handleMove(e.touches[0].clientY);
    };
    const stopDrag = () => setIsDraggingSplit(false);

    window.addEventListener("mousemove", onMouseMove);
    window.addEventListener("touchmove", onTouchMove);
    window.addEventListener("mouseup", stopDrag);
    window.addEventListener("touchend", stopDrag);
    return () => {
      window.removeEventListener("mousemove", onMouseMove);
      window.removeEventListener("touchmove", onTouchMove);
      window.removeEventListener("mouseup", stopDrag);
      window.removeEventListener("touchend", stopDrag);
    };
  }, [isDraggingSplit]);

  const handleBarcodeScan = async (e) => {
    e.preventDefault();
    const code = skuInput.trim();
    if (!code) return;

    const localMatch = itemsData.find(
      (i) => i.sku && i.sku.toLowerCase() === code.toLowerCase()
    );
    if (localMatch) {
      if (addToCart(localMatch)) {
        toast.success(`Scanned: ${localMatch.name}`);
      }
      setSkuInput("");
      return;
    }

    try {
      const res = await findItemBySku(code);
      if (res.data && addToCart(res.data)) {
        toast.success(`Scanned: ${res.data.name}`);
      }
      setSkuInput("");
    } catch {
      toast.error(`No item found for SKU "${code}"`);
    }
  };

  const handleResume = (billId) => {
    const resumed = resumeParkedBill(billId);
    if (resumed) {
      setCustomerName(resumed.customerName || "");
      setMobileNumber(resumed.mobileNumber || "");
    }
  };

  return (
    <div className="explore-container text-light">
      <div className="left-column" ref={leftColRef}>
        {/* Top Search & Barcode Bar (always visible above All Items) */}
        <div className="row g-2 align-items-center pb-2 mb-2 border-bottom border-secondary">
          <div className="col-md-7">
            <div className="input-group input-group-sm">
              <span className="input-group-text bg-warning text-dark border-warning">
                <i className="bi bi-search"></i>
              </span>
              <input
                type="text"
                className="form-control bg-dark text-light border-secondary"
                placeholder={t("pos_search_placeholder")}
                value={searchText}
                onChange={(e) => setSearchText(e.target.value)}
              />
              {searchText && (
                <button
                  type="button"
                  className="btn btn-outline-secondary text-light"
                  onClick={() => setSearchText("")}
                  title="Clear search"
                >
                  ×
                </button>
              )}
            </div>
          </div>

          <div className="col-md-5">
            <form onSubmit={handleBarcodeScan}>
              <div className="input-group input-group-sm">
                <span className="input-group-text bg-dark text-warning border-secondary">
                  <i className="bi bi-upc-scan"></i>
                </span>
                <input
                  ref={skuRef}
                  type="text"
                  className="form-control bg-dark text-light border-secondary"
                  placeholder={t("pos_scan_placeholder")}
                  aria-label="Scan an item QR barcode or enter its SKU"
                  value={skuInput}
                  onChange={(e) => setSkuInput(e.target.value)}
                />
                <button
                  type="button"
                  className={`btn ${voiceListening ? "btn-danger" : "btn-outline-info"}`}
                  onClick={startVoiceOrder}
                  disabled={voiceListening || voiceLoading}
                  title="Speak items and review them before adding to the cart"
                  aria-label="Add items by voice"
                >
                  <i className={`bi ${voiceListening ? "bi-mic-fill" : "bi-mic"} me-1`}></i>
                  {voiceListening ? "Listening" : voiceLoading ? "Checking" : "Voice"}
                </button>
              </div>
              <div className="form-text text-light text-opacity-50">
                Focus here or press F2. Scan the product code; most USB scanners submit with Enter.
              </div>
            </form>
          </div>
        </div>

        {voiceDraft.length > 0 && (
          <div className="bg-dark border border-info rounded p-2 mb-2">
            <div className="d-flex justify-content-between align-items-center mb-2">
              <strong className="text-info">Review voice order</strong>
              <button type="button" className="btn btn-sm btn-outline-secondary" onClick={() => setVoiceDraft([])}>Cancel</button>
            </div>
            {voiceDraft.map((line, index) => (
              <div key={`${line.itemId || line.itemName}-${index}`} className="d-flex justify-content-between align-items-center gap-2 small py-1 border-top border-secondary">
                {line.itemId ? (
                  <span className="text-light">{line.itemName}</span>
                ) : (
                  <select
                    className="form-select form-select-sm"
                    value=""
                    onChange={(event) => {
                      const item = itemsData.find((candidate) => candidate.itemId === event.target.value);
                      if (item) setVoiceDraft((current) => current.map((entry, i) => i === index
                        ? { ...entry, itemId: item.itemId, itemName: item.name, matchStatus: "MATCHED" }
                        : entry));
                    }}
                    aria-label={`Match voice item ${line.itemName}`}
                  >
                    <option value="">Match “{line.itemName}” to catalog item</option>
                    {itemsData.map((item) => <option key={item.itemId} value={item.itemId}>{item.name}</option>)}
                  </select>
                )}
                <input
                  className="form-control form-control-sm"
                  style={{ width: "86px" }}
                  type="number"
                  min="1"
                  max="100"
                  value={line.quantity}
                  onChange={(event) => setVoiceDraft((current) => current.map((entry, i) =>
                    i === index ? { ...entry, quantity: Number(event.target.value) } : entry))}
                  aria-label={`Quantity for ${line.itemName}`}
                />
              </div>
            ))}
            <button
              type="button"
              className="btn btn-info btn-sm mt-2"
              onClick={confirmVoiceOrder}
              disabled={voiceDraft.some((line) => !line.itemId)}
            >
              Confirm and add to cart
            </button>
          </div>
        )}

        <div
          className="first-row"
          style={{
            overflowY: "auto",
            height: `${categoryHeight}px`,
            minHeight: "96px",
            flexShrink: 0,
            flex: "none",
          }}
        >
          <DisplayCategory
            setSelectedCategory={setSelectedCategory}
            selectedCategory={selectedCategory}
            categories={categories}
            searchText={searchText}
          />
        </div>

        {/* Extendable Resizable Partition Handle */}
        <div
          className={`pos-split-handle ${isDraggingSplit ? "dragging" : ""}`}
          onMouseDown={() => setIsDraggingSplit(true)}
          onTouchStart={() => setIsDraggingSplit(true)}
          onDoubleClick={() => setCategoryHeight((h) => (h > 260 ? 185 : 320))}
          title="Drag up or down to extend Categories / Items partition (double-click to toggle)"
        >
          <span className="pos-split-grip"></span>
          <span className="small text-light text-opacity-50" style={{ fontSize: "0.68rem" }}>
            Drag to resize
          </span>
        </div>

        <div className="second-row flex-grow-1" style={{ overflowY: "auto" }}>
          <DisplayItems
            selectedCategory={selectedCategory}
            searchText={searchText}
            onClearFilters={() => {
              setSelectedCategory("");
              setSearchText("");
            }}
          />
        </div>
      </div>

      <div className="right-column d-flex flex-column" style={{ overflowY: "auto" }}>
        {parkedBills.length > 0 && (
          <div className="p-2 bg-dark border-bottom border-secondary">
            <div className="small text-warning fw-bold mb-1">
              <i className="bi bi-clock-history me-1"></i>
              Parked Bills ({parkedBills.length})
            </div>
            <div className="d-flex flex-wrap gap-1">
              {parkedBills.map((bill) => (
                <div key={bill.id} className="btn-group btn-group-sm">
                  <button
                    type="button"
                    className="btn btn-outline-warning btn-sm"
                    onClick={() => handleResume(bill.id)}
                  >
                    {bill.customerName} (₹{Number(bill.total).toFixed(0)})
                  </button>
                  <button
                    type="button"
                    className="btn btn-outline-danger btn-sm"
                    onClick={() => discardParkedBill(bill.id)}
                    title="Discard"
                  >
                    ×
                  </button>
                </div>
              ))}
            </div>
          </div>
        )}

        <div className="customer-form-container">
          <CustomerForm
            customerName={customerName}
            mobileNumber={mobileNumber}
            setCustomerName={setCustomerName}
            setMobileNumber={setMobileNumber}
            loyaltyCustomer={loyaltyCustomer}
            setLoyaltyCustomer={setLoyaltyCustomer}
            redeemPoints={redeemPoints}
            setRedeemPoints={setRedeemPoints}
          />
        </div>

        <hr className="my-2 text-light" />

        <div className="cart-items-container flex-grow-1" style={{ minHeight: "140px", overflowY: "auto" }}>
          <CardItems />
        </div>

        <hr className="my-2 text-light" />

        <div className="cart-summary-container">
          <CardSummary
            customerName={customerName}
            mobileNumber={mobileNumber}
            setCustomerName={setCustomerName}
            setMobileNumber={setMobileNumber}
            redeemPoints={redeemPoints}
            setRedeemPoints={setRedeemPoints}
            setLoyaltyCustomer={setLoyaltyCustomer}
          />
        </div>
      </div>
    </div>
  );
};

export default Explore;
