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
import { fetchCurrentShift } from "../../service/ShiftService";
import ShiftDrawerModal from "../../components/ShiftDrawerModal/ShiftDrawerModal";
import { useViewportMode } from "../../util/useViewportMode";
import { formatInrExact } from "../../util/formatCurrency";
import toast from "react-hot-toast";

const CHECKOUT_RESERVED_HEIGHT = 220 + 32 + 24;

const normalizeCatalogPhrase = (value) => String(value || "")
  .toLocaleLowerCase()
  .replace(/[^\p{L}\p{N}]+/gu, " ")
  .trim()
  .replace(/\s+/g, " ");

const findExactCategory = (categories, phrase) => {
  const normalizedPhrase = normalizeCatalogPhrase(phrase);
  if (!normalizedPhrase) return null;
  return categories.find((category) => normalizeCatalogPhrase(category.name) === normalizedPhrase) || null;
};

const matchVoiceTranscriptLocally = (catalog, transcript) => {
  const segments = String(transcript || "").split(/[,;]|\b(?:and|then|also|plus)\b/i);
  const lines = [];
  const fillers = /\b(?:add|put|place|buy|get|need|want|please|in|to|the|a|an|cart|of|item|items|product|products|category|categories|qty|quantity|one|two|three|four|five|six|seven|eight|nine|ten|\d+)\b/g;
  const quantityWords = { one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10 };

  for (const segment of segments) {
    const normalizedSegment = normalizeCatalogPhrase(segment);
    const phrase = normalizedSegment.replace(fillers, " ").replace(/\s+/g, " ").trim();
    if (!phrase) continue;

    const quantityNumber = normalizedSegment.match(/\b\d{1,3}\b/);
    const quantityWord = normalizedSegment.match(/\b(one|two|three|four|five|six|seven|eight|nine|ten)\b/);
    const quantity = Math.max(1, Math.min(100, Number(quantityNumber?.[0]) || quantityWords[quantityWord?.[0]] || 1));
    const ranked = catalog.map((item) => {
      const name = normalizeCatalogPhrase(item.name);
      const sku = normalizeCatalogPhrase(item.sku);
      const category = normalizeCatalogPhrase(item.categoryName);
      let score = 0;
      if (phrase === name) score = 10000;
      else if (phrase === sku) score = 9500;
      else if (name && name.includes(phrase)) score = 8000 + phrase.length;
      else if (sku && sku.includes(phrase)) score = 7000 + phrase.length;
      else if (name && phrase.includes(name)) score = 6000 + name.length;
      else if (category && category === phrase) score = 5000;
      else if (category && category.includes(phrase)) score = 4000 + phrase.length;
      return { item, score };
    }).filter((entry) => entry.score > 0).sort((a, b) => b.score - a.score);

    if (!ranked.length || (ranked[1] && ranked[1].score === ranked[0].score)) continue;
    const { item } = ranked[0];
    lines.push({
      itemId: item.itemId,
      itemName: item.name,
      quantity,
      stockQuantity: item.stockQuantity,
      matchStatus: "MATCHED",
    });
  }

  return lines;
};

const Explore = () => {
  const {
    categories,
    itemsData,
    CardItems: cartItems = [],
    addToCart,
    addItemsToCart,
    parkedBills,
    resumeParkedBill,
    discardParkedBill,
    customerName,
    setCustomerName,
    mobileNumber,
    setMobileNumber,
    customerEmail,
    setCustomerEmail,
    loyaltyCustomer,
    setLoyaltyCustomer,
    redeemPoints,
    setRedeemPoints,
    t,
    languageMeta,
  } = useContext(AppContext);
  const [selectedCategory, setSelectedCategory] = useState("");
  const [searchText, setSearchText] = useState("");
  const [categoryHeight, setCategoryHeight] = useState(215);
  const [isDraggingSplit, setIsDraggingSplit] = useState(false);
  const [isDraggingColumns, setIsDraggingColumns] = useState(false);
  const [activeCheckoutResize, setActiveCheckoutResize] = useState(null);
  const [checkoutCustomerHeight, setCheckoutCustomerHeight] = useState(() => {
    try {
      const saved = Number(localStorage.getItem("pos-checkout-customer-height"));
      return saved >= 100 && saved <= 300 ? saved : 108;
    } catch {
      return 108;
    }
  });
  const [checkoutCartHeight, setCheckoutCartHeight] = useState(() => {
    try {
      const saved = Number(localStorage.getItem("pos-checkout-cart-height"));
      return saved >= 90 && saved <= 420 ? saved : 150;
    } catch {
      return 150;
    }
  });
  const [columnRatio, setColumnRatio] = useState(() => {
    try {
      const saved = Number(localStorage.getItem("pos-column-ratio"));
      return saved >= 0.48 && saved <= 0.74 ? saved : 0.64;
    } catch {
      return 0.64;
    }
  });
  const workspaceRef = useRef(null);
  const leftColRef = useRef(null);
  const rightColRef = useRef(null);
  const customerSectionRef = useRef(null);
  const cartSectionRef = useRef(null);
  const catalogSearchRef = useRef(null);
  const voiceRecognitionRef = useRef(null);
  const voiceStoppedByUserRef = useRef(false);
  const [voiceListening, setVoiceListening] = useState(false);
  const [voiceLoading, setVoiceLoading] = useState(false);
  const [voiceDraft, setVoiceDraft] = useState([]);

  useEffect(() => () => voiceRecognitionRef.current?.stop(), []);

  useEffect(() => {
    const onKeyDown = (event) => {
      if (event.key === "F2") {
        const target = event.target;
        const editing = target instanceof HTMLElement
          && (target.matches("input, textarea, select") || target.isContentEditable);
        if (editing && target !== catalogSearchRef.current) return;
        event.preventDefault();
        catalogSearchRef.current?.focus();
        catalogSearchRef.current?.select();
      } else if (event.key === "Escape" && document.activeElement === catalogSearchRef.current) {
        setSearchText("");
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const stopVoiceOrder = () => {
    voiceStoppedByUserRef.current = true;
    try {
      voiceRecognitionRef.current?.stop();
    } catch {
      // Recognition may already be closing.
    }
    voiceRecognitionRef.current = null;
    setVoiceListening(false);
  };

  const toggleVoiceOrder = () => {
    if (voiceListening) {
      stopVoiceOrder();
      return;
    }
    const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SpeechRecognition) {
      toast.error("Voice input is not supported in this browser. Use Chrome or enter a SKU.", { id: "voice-status" });
      return;
    }
    voiceStoppedByUserRef.current = false;
    const recognition = new SpeechRecognition();
    recognition.lang = languageMeta?.speechLocale || "en-IN";
    recognition.interimResults = false;
    recognition.maxAlternatives = 1;
    recognition.onstart = () => setVoiceListening(true);
    recognition.onerror = (event) => {
      setVoiceListening(false);
      voiceRecognitionRef.current = null;
      if (voiceStoppedByUserRef.current || event?.error === "aborted") return;
      toast.error("Could not hear the order. Please try again.", { id: "voice-status" });
    };
    recognition.onend = () => {
      setVoiceListening(false);
      voiceRecognitionRef.current = null;
    };
    recognition.onresult = async (event) => {
      if (voiceStoppedByUserRef.current) return;
      const transcript = event.results?.[0]?.[0]?.transcript?.trim();
      if (!transcript) return;
      const categoryMatch = findExactCategory(categories, transcript);
      if (categoryMatch) {
        setSelectedCategory(categoryMatch.categoryId);
        setSearchText("");
        setVoiceDraft([]);
        return;
      }
      const localMatches = matchVoiceTranscriptLocally(itemsData, transcript);
      if (localMatches.length) {
        setVoiceDraft(localMatches);
        return;
      }
      setVoiceLoading(true);
      try {
        const response = await parseVoiceCart(transcript, languageMeta?.aiName || "English");
        if (voiceStoppedByUserRef.current) return;
        const lines = response.data?.lines || [];
        setVoiceDraft(lines.length ? lines : [{ itemName: transcript, quantity: 1, itemId: "", matchStatus: "UNMATCHED" }]);
      } catch {
        if (!voiceStoppedByUserRef.current) {
          setVoiceDraft([{ itemName: transcript, quantity: 1, itemId: "", matchStatus: "UNMATCHED" }]);
        }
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

  useEffect(() => {
    if (!isDraggingColumns) return undefined;
    const onPointerMove = (event) => {
      const workspace = workspaceRef.current;
      const rect = workspace?.getBoundingClientRect();
      if (!rect || rect.width <= 0) return;
      const styles = window.getComputedStyle(workspace);
      const leftPadding = Number.parseFloat(styles.paddingLeft) || 0;
      const rightPadding = Number.parseFloat(styles.paddingRight) || 0;
      const availableWidth = Math.max(1, rect.width - leftPadding - rightPadding - 14);
      const next = Math.max(0.48, Math.min(0.74, (event.clientX - rect.left - leftPadding) / availableWidth));
      setColumnRatio(next);
      try {
        localStorage.setItem("pos-column-ratio", String(next));
      } catch {
        // Resizing still works if storage is unavailable.
      }
    };
    const stopDrag = () => setIsDraggingColumns(false);
    window.addEventListener("pointermove", onPointerMove);
    window.addEventListener("pointerup", stopDrag);
    window.addEventListener("pointercancel", stopDrag);
    return () => {
      window.removeEventListener("pointermove", onPointerMove);
      window.removeEventListener("pointerup", stopDrag);
      window.removeEventListener("pointercancel", stopDrag);
    };
  }, [isDraggingColumns]);

  useEffect(() => {
    if (!activeCheckoutResize) return undefined;
    const resize = (event) => {
      const panel = rightColRef.current;
      const panelRect = panel?.getBoundingClientRect();
      if (!panelRect) return;
      const parkedHeight = panel.querySelector(".parked-bills-panel")?.getBoundingClientRect().height || 0;
      const reservedHeight = CHECKOUT_RESERVED_HEIGHT + parkedHeight;
      if (activeCheckoutResize === "customer") {
        const customerRect = customerSectionRef.current?.getBoundingClientRect();
        if (!customerRect) return;
        const maximum = Math.max(100, Math.min(300, panelRect.height - checkoutCartHeight - reservedHeight));
        const next = Math.max(100, Math.min(maximum, event.clientY - customerRect.top));
        setCheckoutCustomerHeight(next);
        try { localStorage.setItem("pos-checkout-customer-height", String(Math.round(next))); } catch { /* ignore */ }
      } else {
        const cartRect = cartSectionRef.current?.getBoundingClientRect();
        if (!cartRect) return;
        const maximum = Math.max(90, Math.min(420, panelRect.height - checkoutCustomerHeight - reservedHeight));
        const next = Math.max(90, Math.min(maximum, event.clientY - cartRect.top));
        setCheckoutCartHeight(next);
        try { localStorage.setItem("pos-checkout-cart-height", String(Math.round(next))); } catch { /* ignore */ }
      }
    };
    const stop = () => setActiveCheckoutResize(null);
    window.addEventListener("pointermove", resize);
    window.addEventListener("pointerup", stop);
    window.addEventListener("pointercancel", stop);
    return () => {
      window.removeEventListener("pointermove", resize);
      window.removeEventListener("pointerup", stop);
      window.removeEventListener("pointercancel", stop);
    };
  }, [activeCheckoutResize, checkoutCartHeight, checkoutCustomerHeight]);

  const handleCatalogSearch = async (e) => {
    e.preventDefault();
    const query = searchText.trim();
    if (!query) return;

    const categoryMatch = findExactCategory(categories, query);
    if (categoryMatch) {
      setSelectedCategory(categoryMatch.categoryId);
      return;
    }

    const normalizedQuery = query.toLocaleLowerCase();
    const skuMatch = itemsData.find((item) => item.sku?.trim().toLocaleLowerCase() === normalizedQuery);
    const exactNameMatches = itemsData.filter((item) => item.name.trim().toLocaleLowerCase() === normalizedQuery);
    const matchingItem = skuMatch || (exactNameMatches.length === 1 ? exactNameMatches[0] : null);

    if (matchingItem) {
      if (addToCart(matchingItem)) {
        toast.success(`Added: ${matchingItem.name}`);
        setSearchText("");
        setSelectedCategory("");
      }
      return;
    }

    if (exactNameMatches.length > 1) {
      toast.error("More than one product has that name. Choose the correct one from the filtered results.");
      return;
    }

    const alreadySearching = itemsData.some((item) =>
      item.name.toLocaleLowerCase().includes(normalizedQuery)
      || item.sku?.toLocaleLowerCase().includes(normalizedQuery)
      || item.categoryName?.toLocaleLowerCase().includes(normalizedQuery)
      || item.description?.toLocaleLowerCase().includes(normalizedQuery)
    );
    if (alreadySearching) return;

    try {
      const res = await findItemBySku(query);
      if (res.data && addToCart(res.data)) {
        toast.success(`Added: ${res.data.name}`);
        setSearchText("");
        setSelectedCategory("");
      }
    } catch (error) {
      if (error.response?.status === 404) {
        // Search results already show an empty state; avoid stacking a toast over the POS.
      } else {
        toast.error(error.response?.data?.message || "Could not search the catalog");
      }
    }
  };

  const handleResume = (billId) => {
    const resumed = resumeParkedBill(billId);
    if (resumed) {
      setCustomerName(resumed.customerName || "");
      setMobileNumber(resumed.mobileNumber || "");
    }
  };

  const [shiftModalOpen, setShiftModalOpen] = useState(false);
  const [activeShift, setActiveShift] = useState(null);
  const { isMobile } = useViewportMode();
  const [mobilePane, setMobilePane] = useState("catalog");

  const mobileCartCount = cartItems.reduce((sum, item) => sum + (Number(item.quantity) || 0), 0);
  const mobileCartTotal = cartItems.reduce(
    (sum, item) => sum + (Number(item.price) || 0) * (Number(item.quantity) || 0),
    0,
  );

  useEffect(() => {
    fetchCurrentShift().then((res) => setActiveShift(res.data || null)).catch(() => {});
  }, []);

  return (
    <div
      className={`explore-container text-light${isDraggingColumns ? " is-resizing-columns" : ""}${isMobile ? ` is-mobile-pos is-mobile-${mobilePane}` : ""}`}
      ref={workspaceRef}
      style={{ "--pos-left-ratio": columnRatio }}
    >
      <div className="left-column" ref={leftColRef}>
        {/* One search field handles item text, SKU, and barcode input. */}
        <div className="row g-2 align-items-center pb-2 mb-2 border-bottom border-secondary">
          <div className="col-12">
            <form onSubmit={handleCatalogSearch}>
              <div className="input-group input-group-sm">
                <span className="input-group-text bg-warning text-dark border-warning" aria-hidden="true">
                  <i className="bi bi-search"></i>
                </span>
                <input
                  ref={catalogSearchRef}
                  type="search"
                  className="form-control bg-dark text-light border-secondary"
                  placeholder={t("pos_search_placeholder")}
                  aria-label={t("pos_search_placeholder")}
                  aria-describedby="catalog-search-help"
                  autoComplete="off"
                  value={searchText}
                  onChange={(event) => {
                    const value = event.target.value;
                    setSearchText(value);
                    const categoryMatch = findExactCategory(categories, value);
                    if (categoryMatch) setSelectedCategory(categoryMatch.categoryId);
                  }}
                />
                {searchText && (
                  <button
                    type="button"
                    className="btn btn-outline-secondary text-light"
                    onClick={() => setSearchText("")}
                    title="Clear search"
                    aria-label="Clear search"
                  >
                    ×
                  </button>
                )}
                <button
                  type="button"
                  className={`btn ${voiceListening ? "btn-danger" : "btn-outline-info"}`}
                  onClick={toggleVoiceOrder}
                  disabled={voiceLoading}
                  title={voiceListening ? "Stop voice listening" : "Speak items and review them before adding to the cart"}
                  aria-label={voiceListening ? "Stop voice listening" : "Add items by voice"}
                >
                  <i className={`bi ${voiceListening ? "bi-stop-circle-fill" : "bi-mic"} me-1`}></i>
                  {voiceListening ? "Stop" : voiceLoading ? "Checking" : "Voice"}
                </button>
                <button
                  type="button"
                  className={`btn ${activeShift ? "btn-outline-success" : "btn-outline-warning"}`}
                  onClick={() => setShiftModalOpen(true)}
                  title={activeShift ? `Shift ${activeShift.shiftId} open` : "Open or close cash drawer shift"}
                >
                  <i className="bi bi-cash-coin me-1"></i>
                  {activeShift ? "Shift Open" : "Cash Drawer"}
                </button>
              </div>
              <span id="catalog-search-help" className="visually-hidden">
                Scan or type a product name, SKU, or barcode, then press Enter to add an exact match. Press F2 to focus search; Escape clears it.
              </span>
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

      <div
        className={`pos-column-resizer${isDraggingColumns ? " dragging" : ""}`}
        role="separator"
        aria-label="Resize product catalog and checkout panels"
        aria-orientation="vertical"
        aria-valuemin="48"
        aria-valuemax="74"
        aria-valuenow={Math.round(columnRatio * 100)}
        tabIndex={0}
        onPointerDown={(event) => {
          event.preventDefault();
          setIsDraggingColumns(true);
        }}
        onDoubleClick={() => {
          setColumnRatio(0.64);
          try { localStorage.setItem("pos-column-ratio", "0.64"); } catch { /* ignore */ }
        }}
        onKeyDown={(event) => {
          if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
            event.preventDefault();
            const delta = event.key === "ArrowLeft" ? -0.02 : 0.02;
            setColumnRatio((current) => {
              const next = Math.max(0.48, Math.min(0.74, current + delta));
              try { localStorage.setItem("pos-column-ratio", String(next)); } catch { /* ignore */ }
              return next;
            });
          }
        }}
        title="Drag to resize the catalog and checkout panels; double-click to reset"
      >
        <span />
      </div>

      <div
        className={`right-column${activeCheckoutResize ? " is-resizing-checkout" : ""}`}
        ref={rightColRef}
        style={{
          "--pos-checkout-customer-height": `${checkoutCustomerHeight}px`,
          "--pos-checkout-cart-height": `${checkoutCartHeight}px`,
        }}
      >
        {parkedBills.length > 0 && (
          <div className="parked-bills-panel p-2 bg-dark border-bottom border-secondary">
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

        <div className="customer-form-container" ref={customerSectionRef}>
          <CustomerForm
            customerName={customerName}
            mobileNumber={mobileNumber}
            setCustomerName={setCustomerName}
            setMobileNumber={setMobileNumber}
            customerEmail={customerEmail}
            setCustomerEmail={setCustomerEmail}
            loyaltyCustomer={loyaltyCustomer}
            setLoyaltyCustomer={setLoyaltyCustomer}
            redeemPoints={redeemPoints}
            setRedeemPoints={setRedeemPoints}
          />
        </div>

        <div
          className={`checkout-section-resizer${activeCheckoutResize === "customer" ? " dragging" : ""}`}
          role="separator"
          aria-label="Resize customer details and cart sections"
          aria-orientation="horizontal"
          aria-valuemin={100}
          aria-valuemax={300}
          aria-valuenow={Math.round(checkoutCustomerHeight)}
          tabIndex={0}
          onPointerDown={(event) => {
            event.preventDefault();
            setActiveCheckoutResize("customer");
          }}
          onKeyDown={(event) => {
            if (event.key === "ArrowUp" || event.key === "ArrowDown") {
              event.preventDefault();
              const delta = event.key === "ArrowUp" ? -10 : 10;
              const panel = rightColRef.current;
              const panelHeight = panel?.getBoundingClientRect().height || 0;
              const parkedHeight = panel?.querySelector(".parked-bills-panel")?.getBoundingClientRect().height || 0;
              const maximum = Math.max(100, Math.min(300, panelHeight - checkoutCartHeight - CHECKOUT_RESERVED_HEIGHT - parkedHeight));
              setCheckoutCustomerHeight((current) => {
                const next = Math.max(100, Math.min(maximum, current + delta));
                try { localStorage.setItem("pos-checkout-customer-height", String(next)); } catch { /* ignore */ }
                return next;
              });
            }
          }}
          title="Drag to resize customer details"
        ><span /></div>

        <div className="cart-items-container" ref={cartSectionRef}>
          <div className="cart-items-heading">
            <strong>{t("pos_cart_title").replace("{count}", cartItems.length)}</strong>
          </div>
          <CardItems />
        </div>

        <div
          className={`checkout-section-resizer${activeCheckoutResize === "cart" ? " dragging" : ""}`}
          role="separator"
          aria-label="Resize cart items and bill summary"
          aria-orientation="horizontal"
          aria-valuemin={90}
          aria-valuemax={420}
          aria-valuenow={Math.round(checkoutCartHeight)}
          tabIndex={0}
          onPointerDown={(event) => {
            event.preventDefault();
            setActiveCheckoutResize("cart");
          }}
          onKeyDown={(event) => {
            if (event.key === "ArrowUp" || event.key === "ArrowDown") {
              event.preventDefault();
              const delta = event.key === "ArrowUp" ? -12 : 12;
              const panel = rightColRef.current;
              const panelHeight = panel?.getBoundingClientRect().height || 0;
              const parkedHeight = panel?.querySelector(".parked-bills-panel")?.getBoundingClientRect().height || 0;
              const maximum = Math.max(90, Math.min(420, panelHeight - checkoutCustomerHeight - CHECKOUT_RESERVED_HEIGHT - parkedHeight));
              setCheckoutCartHeight((current) => {
                const next = Math.max(90, Math.min(maximum, current + delta));
                try { localStorage.setItem("pos-checkout-cart-height", String(next)); } catch { /* ignore */ }
                return next;
              });
            }
          }}
          title="Drag to resize cart and bill summary"
        ><span /></div>

        <div className="cart-summary-container">
          <CardSummary
            customerName={customerName}
            mobileNumber={mobileNumber}
            customerEmail={customerEmail}
            setCustomerName={setCustomerName}
            setMobileNumber={setMobileNumber}
            setCustomerEmail={setCustomerEmail}
            redeemPoints={redeemPoints}
            setRedeemPoints={setRedeemPoints}
            setLoyaltyCustomer={setLoyaltyCustomer}
          />
        </div>
      </div>
      <ShiftDrawerModal
        open={shiftModalOpen}
        onClose={() => setShiftModalOpen(false)}
        onShiftChange={setActiveShift}
      />
      {isMobile && (
        <nav className="mobile-pos-bar" aria-label="Switch POS view">
          <button
            type="button"
            className={`mobile-pos-tab${mobilePane === "catalog" ? " active" : ""}`}
            onClick={() => setMobilePane("catalog")}
          >
            <i className="bi bi-grid-fill" aria-hidden="true" />
            <span>Catalog</span>
          </button>
          <button
            type="button"
            className={`mobile-pos-tab${mobilePane === "cart" ? " active" : ""}`}
            onClick={() => setMobilePane("cart")}
          >
            <i className="bi bi-cart3" aria-hidden="true" />
            <span>Cart ({mobileCartCount})</span>
            {mobileCartCount > 0 && (
              <strong className="mobile-pos-total">{formatInrExact(mobileCartTotal)}</strong>
            )}
          </button>
        </nav>
      )}
    </div>
  );
};

export default Explore;
