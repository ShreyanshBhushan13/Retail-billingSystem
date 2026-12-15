import { createContext, useCallback, useEffect, useState } from "react";
import toast from "react-hot-toast";
import { fetchCategories } from "../service/CategoryService.js";
import { fetchItems } from "../service/ItemService.js";
import { fetchPublicStoreSettings, fetchStoreSettings } from "../service/SettingsService.js";
import { fetchMyProfile } from "../service/AuthService.js";
import { getLanguageMeta, translate } from "../i18n/translations.js";
import { syncOfflineQueue } from "../util/offlineSync.js";
import { createOrder, reconcileOfflinePayment, sendOrderReceipt } from "../service/OrderService.js";
import {
  enqueueOfflineOrder,
  archiveReviewedOfflineOrder,
  listOfflineOrders,
  listRecentlySyncedOrders,
  loadCatalogCache,
  markOfflineOrderNeedsReview,
  markOfflineOrderSynced,
  removeOfflineOrder,
  saveCatalogCache,
} from "../util/offlinePosDb.js";

// eslint-disable-next-line react-refresh/only-export-components
export const AppContext = createContext(null);

const PARKED_BILLS_KEY = "pos_parked_bills";
const LANG_KEY = "pos_app_language";

export const AppContextProvider = (props) => {
  const [itemsData, setItemsData] = useState([]);
  const [categories, setCategories] = useState([]);
  const [storeSettings, setStoreSettings] = useState({
    storeId: "store-default",
    storeCode: "RETAIL-01",
    shopType: "GENERAL",
    shopName: "HisabKitab Store",
    tagline: "Smart Billing. Smarter Business.",
    phone: "",
    email: "",
    address: "",
    upiVpa: "retailpos@upi",
    receiptFooter: "Thank you for shopping with us!",
    loyaltyEnabled: true,
    loyaltyEarnPercent: 1,
    loyaltyPointValue: 1,
    loyaltyMinOrderAmount: 0,
    loyaltyValidUntil: "",
    logoUrl: "",
  });
  const [auth, setAuth] = useState({ token: null, role: null });
  const [currentUser, setCurrentUser] = useState(null);
  const [authLoading, setAuthLoading] = useState(true);
  const [isOnline, setIsOnline] = useState(() => (typeof navigator !== "undefined" ? navigator.onLine : true));
  const [pendingOfflineOrders, setPendingOfflineOrders] = useState([]);
  const [syncedOfflineOrders, setSyncedOfflineOrders] = useState([]);
  const [syncingOffline, setSyncingOffline] = useState(false);
  const [language, setLanguageState] = useState(() => localStorage.getItem(LANG_KEY) || "en");

  const setLanguage = (code) => {
    setLanguageState(code);
    try {
      localStorage.setItem(LANG_KEY, code);
    } catch {
      // ignore
    }
  };

  const languageMeta = getLanguageMeta(language);
  const t = useCallback((key) => translate(language, key), [language]);
  const [CardItems, setCardItems] = useState([]);
  const [customerName, setCustomerName] = useState("");
  const [mobileNumber, setMobileNumber] = useState("");
  const [customerEmail, setCustomerEmail] = useState("");
  const [loyaltyCustomer, setLoyaltyCustomer] = useState(null);
  const [redeemPoints, setRedeemPoints] = useState(0);
  const [parkedBills, setParkedBills] = useState(() => {
    try {
      const saved = localStorage.getItem(PARKED_BILLS_KEY);
      return saved ? JSON.parse(saved) : [];
    } catch {
      return [];
    }
  });

  const persistParked = (bills) => {
    setParkedBills(bills);
    try {
      localStorage.setItem(PARKED_BILLS_KEY, JSON.stringify(bills));
    } catch {
      // ignore storage quota errors
    }
  };

  const refreshStoreSettings = useCallback(async (hasToken) => {
    try {
      const sRes = hasToken ? await fetchStoreSettings() : await fetchPublicStoreSettings();
      if (sRes?.data) {
        setStoreSettings(sRes.data);
        return;
      }
    } catch {
      if (hasToken) {
        try {
          const pubRes = await fetchPublicStoreSettings();
          if (pubRes?.data) setStoreSettings(pubRes.data);
        } catch {
          // fallback defaults
        }
      }
    }
  }, []);

  const refreshCatalog = useCallback(async () => {
    const token = localStorage.getItem("token");
    if (!token) return;
    try {
      const [catRes, itemRes] = await Promise.all([fetchCategories(), fetchItems()]);
      const cats = catRes.data || [];
      const items = itemRes.data || [];
      setCategories(cats);
      setItemsData(items);
      saveCatalogCache(storeSettings?.storeId || "default", { categories: cats, itemsData: items });
    } catch (error) {
      const status = error.response?.status;
      if (status === 401 || status === 403) {
        localStorage.removeItem("token");
        localStorage.removeItem("role");
        setAuth({ token: null, role: null });
        setCategories([]);
        setItemsData([]);
        return;
      }
      if (!error.response) {
        const cached = await loadCatalogCache(storeSettings?.storeId || "default");
        if (cached) {
          setCategories(cached.categories || []);
          setItemsData(cached.itemsData || []);
          return;
        }
      }
      console.error("Failed to refresh catalog", error);
    }
  }, [storeSettings?.storeId]);

  const refreshCurrentUser = useCallback(async () => {
    const token = localStorage.getItem("token");
    if (!token) {
      setCurrentUser(null);
      return;
    }
    try {
      const res = await fetchMyProfile();
      if (res?.data) {
        setCurrentUser(res.data);
      }
    } catch {
      // ignore profile fetch error if token expired
    }
  }, []);

  const refreshPendingOfflineOrders = useCallback(async () => {
    const storeId = storeSettings?.storeId || "default";
    const [list, synced] = await Promise.all([
      listOfflineOrders(storeId),
      listRecentlySyncedOrders(storeId),
    ]);
    setPendingOfflineOrders(list);
    setSyncedOfflineOrders(synced);
    return list;
  }, [storeSettings?.storeId]);

  const syncOfflineOrders = useCallback(async () => {
    if (syncingOffline) return 0;
    const queued = await listOfflineOrders(storeSettings?.storeId || "default");
    if (queued.length === 0) return 0;
    const cashOrders = queued.filter((entry) => entry.payload?.paymentMethod?.toUpperCase() === "CASH");
    if (cashOrders.length < queued.length) {
      toast.error("Offline UPI or split bills need manual review; they cannot be synced as paid.");
    }
    if (cashOrders.length === 0) {
      await refreshPendingOfflineOrders();
      return 0;
    }
    setSyncingOffline(true);
    let syncedCount = 0;
    try {
      syncedCount = await syncOfflineQueue(cashOrders, {
        send: (entry) => createOrder(entry.payload),
        remove: removeOfflineOrder,
        onAccepted: async (entry, orderResponse) => {
          await markOfflineOrderSynced(entry, orderResponse.data?.orderId);
          if (orderResponse.data?.paymentDetails?.status === "COMPLETED" && entry.payload?.customerEmail) {
            sendOrderReceipt(orderResponse.data.orderId)
              .then(() => toast.success(`Receipt sent to ${entry.payload.customerEmail}`))
              .catch((error) => toast.error(error.response?.data?.message || "Bill synced, but its receipt email could not be sent."));
          }
        },
        onRejected: async (entry, err) => {
          // Server rejected this specific queued order (e.g. out of stock); keep for manual review or notify
          if (err.response?.status >= 400 && err.response?.status < 500) {
            await markOfflineOrderNeedsReview(entry, err.response?.data?.message || "The server rejected this bill");
          }
          toast.error(`Offline bill ${entry.offlineRef} failed sync: ${err.response?.data?.message || "Rejected"}`);
        },
      });
      if (syncedCount > 0) {
        toast.success(`Synced ${syncedCount} offline bill(s) to server`);
        await refreshCatalog();
      }
    } finally {
      await refreshPendingOfflineOrders();
      setSyncingOffline(false);
    }
    return syncedCount;
  }, [syncingOffline, storeSettings?.storeId, refreshCatalog, refreshPendingOfflineOrders]);

  const queueOfflineOrder = useCallback(async (payload, receiptPreview) => {
    const storeId = storeSettings?.storeId || "default";
    const entry = {
      offlineRef: `${storeId}:${payload?.clientOrderRef || globalThis.crypto?.randomUUID?.() || Date.now()}`,
      displayRef: receiptPreview?.orderId || `OFF-${Date.now()}`,
      storeId,
      payload,
      receiptPreview,
      createdAt: new Date().toISOString(),
    };
    await enqueueOfflineOrder(entry);
    await refreshPendingOfflineOrders();
    return entry;
  }, [storeSettings?.storeId, refreshPendingOfflineOrders]);

  const reviewOfflineOrder = useCallback(async (entry, resolution, paymentReference = "") => {
    if (!entry) return;
    if (resolution === "PAID") {
      const response = await reconcileOfflinePayment(entry.payload, paymentReference);
      await archiveReviewedOfflineOrder(entry, "MANUALLY_RECONCILED", {
        serverOrderId: response.data?.orderId,
        paymentReference: paymentReference.trim(),
      });
      toast.success(`Bill recorded as ${response.data?.orderId || "paid"}`);
    } else {
      await archiveReviewedOfflineOrder(entry, "VOIDED", { reviewNote: "Reviewed and voided as unpaid" });
      toast.success("Offline bill voided and removed from the pending queue");
    }
    await refreshPendingOfflineOrders();
    if (resolution === "PAID") await refreshCatalog();
  }, [refreshPendingOfflineOrders, refreshCatalog]);

  useEffect(() => {
    refreshPendingOfflineOrders();
  }, [refreshPendingOfflineOrders]);

  useEffect(() => {
    const handleOnline = () => {
      setIsOnline(true);
      syncOfflineOrders();
    };
    const handleOffline = () => {
      setIsOnline(false);
    };
    window.addEventListener("online", handleOnline);
    window.addEventListener("offline", handleOffline);
    return () => {
      window.removeEventListener("online", handleOnline);
      window.removeEventListener("offline", handleOffline);
    };
  }, [syncOfflineOrders]);

  useEffect(() => {
    async function loadData() {
      const token = localStorage.getItem("token");
      const role = localStorage.getItem("role");
      if (token && role) {
        setAuth({ token, role });
        await Promise.all([refreshStoreSettings(true), refreshCatalog(), refreshCurrentUser()]);
      } else {
        await refreshStoreSettings(false);
      }
      setAuthLoading(false);
    }
    loadData();
  }, [refreshCatalog, refreshStoreSettings, refreshCurrentUser]);

  useEffect(() => {
    document.title = "HisabKitab";
  }, []);

  const setAuthData = useCallback((token, role) => {
    setAuth({ token, role });
    if (token) {
      refreshStoreSettings(true);
      refreshCatalog();
      refreshCurrentUser();
    } else {
      setCurrentUser(null);
      setCategories([]);
      setItemsData([]);
      setCardItems([]);
      setCustomerName("");
      setMobileNumber("");
      setLoyaltyCustomer(null);
      setRedeemPoints(0);
      refreshStoreSettings(false);
    }
  }, [refreshCatalog, refreshCurrentUser, refreshStoreSettings]);

  const addToCart = (item) => {
    const catalogItem = itemsData.find((i) => i.itemId === item.itemId) || item;
    const availableStock = catalogItem.stockQuantity ?? Infinity;
    if (availableStock <= 0) {
      toast.error(`${item.name} is out of stock`);
      return false;
    }

    const existingItem = CardItems.find((cartItem) => cartItem.itemId === item.itemId);
    if (existingItem) {
      const mult = existingItem.soldInPack && existingItem.unitsPerPack > 1 ? existingItem.unitsPerPack : 1;
      if ((existingItem.quantity + 1) * mult > availableStock) {
        toast.error(`Only ${availableStock} ${catalogItem.baseUnit || "units"} of ${item.name} in stock`);
        return false;
      }
      setCardItems(
        CardItems.map((cartItem) =>
          cartItem.itemId === item.itemId
            ? { ...cartItem, quantity: cartItem.quantity + 1 }
            : cartItem
        )
      );
    } else {
      setCardItems([
        ...CardItems,
        {
          ...item,
          basePrice: Number(catalogItem.price ?? item.price),
          gstRate: catalogItem.gstRate ?? item.gstRate ?? 5.0,
          stockQuantity: availableStock,
          baseUnit: catalogItem.baseUnit || "pcs",
          packUnit: catalogItem.packUnit || "",
          unitsPerPack: catalogItem.unitsPerPack || 1,
          soldInPack: false,
          quantity: 1,
        },
      ]);
    }
    return true;
  };

  const addItemsToCart = (lines) => {
    const nextCart = [...CardItems];
    for (const line of lines || []) {
      const item = itemsData.find((candidate) => candidate.itemId === line.itemId);
      const quantity = Number(line.quantity);
      if (!item || !Number.isInteger(quantity) || quantity <= 0) {
        toast.error("A suggested item or quantity is invalid");
        return false;
      }
      const existingIndex = nextCart.findIndex((cartItem) => cartItem.itemId === item.itemId);
      const existingQuantity = existingIndex >= 0 ? nextCart[existingIndex].quantity : 0;
      const availableStock = item.stockQuantity ?? Infinity;
      if (existingQuantity + quantity > availableStock) {
        toast.error(`Only ${availableStock} units of ${item.name} in stock`);
        return false;
      }
      if (existingIndex >= 0) {
        nextCart[existingIndex] = { ...nextCart[existingIndex], quantity: existingQuantity + quantity };
      } else {
        nextCart.push({
          ...item,
          gstRate: item.gstRate ?? 5.0,
          stockQuantity: availableStock,
          quantity,
        });
      }
    }
    setCardItems(nextCart);
    return true;
  };

  const removeFromCart = (itemId) => {
    setCardItems(CardItems.filter((cartItem) => cartItem.itemId !== itemId));
  };

  const updateQuantity = (itemId, newQuantity) => {
    if (newQuantity <= 0) {
      removeFromCart(itemId);
      return;
    }
    const catalogItem = itemsData.find((i) => i.itemId === itemId);
    const currentCartItem = CardItems.find((c) => c.itemId === itemId);
    const mult = currentCartItem?.soldInPack && currentCartItem?.unitsPerPack > 1 ? currentCartItem.unitsPerPack : 1;
    const availableStock = catalogItem?.stockQuantity ?? Infinity;
    if (newQuantity * mult > availableStock) {
      toast.error(`Only ${availableStock} ${catalogItem?.baseUnit || "units"} available in stock`);
      return;
    }
    setCardItems(
      CardItems.map((cartItem) =>
        cartItem.itemId === itemId ? { ...cartItem, quantity: newQuantity } : cartItem
      )
    );
  };

  const toggleCartItemUnit = (itemId) => {
    const catalogItem = itemsData.find((i) => i.itemId === itemId);
    setCardItems(
      CardItems.map((cartItem) => {
        if (cartItem.itemId !== itemId) return cartItem;
        const unitsPerPack = Number(cartItem.unitsPerPack || catalogItem?.unitsPerPack || 1);
        if (unitsPerPack <= 1 || !(cartItem.packUnit || catalogItem?.packUnit)) {
          return cartItem;
        }
        const nextSoldInPack = !cartItem.soldInPack;
        const basePrice = Number(cartItem.basePrice ?? catalogItem?.price ?? cartItem.price);
        const availableStock = catalogItem?.stockQuantity ?? cartItem.stockQuantity ?? Infinity;
        if (nextSoldInPack && cartItem.quantity * unitsPerPack > availableStock) {
          toast.error(`Need ${cartItem.quantity * unitsPerPack} ${cartItem.baseUnit || "pcs"} for ${cartItem.quantity} ${cartItem.packUnit}`);
          return cartItem;
        }
        return {
          ...cartItem,
          soldInPack: nextSoldInPack,
          price: nextSoldInPack ? Number((basePrice * unitsPerPack).toFixed(2)) : basePrice,
          customUnitPrice: undefined,
        };
      })
    );
  };

  const updateCartLine = (itemId, patch) => {
    setCardItems(
      CardItems.map((cartItem) =>
        cartItem.itemId === itemId ? { ...cartItem, ...patch } : cartItem
      )
    );
  };

  const clearCart = () => {
    setCardItems([]);
  };

  const parkCurrentBill = (customerName, mobileNumber, customerEmail) => {
    if (CardItems.length === 0) {
      toast.error("Cart is empty — nothing to hold");
      return false;
    }
    const total = CardItems.reduce((sum, i) => sum + i.price * i.quantity, 0);
    const bill = {
      id: `HOLD-${Date.now()}`,
      customerName: customerName || "Walk-in Customer",
      mobileNumber: mobileNumber || "",
      customerEmail: customerEmail || "",
      items: CardItems,
      total,
      parkedAt: new Date().toISOString(),
    };
    persistParked([bill, ...parkedBills]);
    clearCart();
    toast.success("Bill parked");
    return true;
  };

  const resumeParkedBill = (billId) => {
    const bill = parkedBills.find((b) => b.id === billId);
    if (!bill) return null;
    setCardItems(bill.items || []);
    setCustomerName(bill.customerName === "Walk-in Customer" ? "" : (bill.customerName || ""));
    setMobileNumber(bill.mobileNumber || "");
    setCustomerEmail(bill.customerEmail || "");
    persistParked(parkedBills.filter((b) => b.id !== billId));
    toast.success(`Resumed bill for ${bill.customerName}`);
    return bill;
  };

  const discardParkedBill = (billId) => {
    persistParked(parkedBills.filter((b) => b.id !== billId));
    toast.success("Parked bill discarded");
  };

  const contextValue = {
    categories,
    setCategories,
    storeSettings,
    setStoreSettings,
    language,
    setLanguage,
    languageMeta,
    t,
    auth,
    authLoading,
    setAuthData,
    currentUser,
    setCurrentUser,
    refreshCurrentUser,
    itemsData,
    setItemsData,
    refreshCatalog,
    addToCart,
    addItemsToCart,
    CardItems,
    removeFromCart,
    updateQuantity,
    toggleCartItemUnit,
    updateCartLine,
    clearCart,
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
    isOnline,
    pendingOfflineOrders,
    syncedOfflineOrders,
    syncingOffline,
    queueOfflineOrder,
    syncOfflineOrders,
    reviewOfflineOrder,
    parkedBills,
    parkCurrentBill,
    resumeParkedBill,
    discardParkedBill,
  };

  return (
    <AppContext.Provider value={contextValue}>
      {props.children}
    </AppContext.Provider>
  );
};
