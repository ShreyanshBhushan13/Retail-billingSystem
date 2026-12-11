import { createContext, useCallback, useEffect, useState } from "react";
import toast from "react-hot-toast";
import { fetchCategories } from "../service/CategoryService.js";
import { fetchItems } from "../service/ItemService.js";
import { fetchPublicStoreSettings, fetchStoreSettings } from "../service/SettingsService.js";
import { getLanguageMeta, translate } from "../i18n/translations.js";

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
  const [authLoading, setAuthLoading] = useState(true);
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
      setCategories(catRes.data || []);
      setItemsData(itemRes.data || []);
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
      console.error("Failed to refresh catalog", error);
    }
  }, []);

  useEffect(() => {
    async function loadData() {
      const token = localStorage.getItem("token");
      const role = localStorage.getItem("role");
      if (token && role) {
        setAuth({ token, role });
        await Promise.all([refreshStoreSettings(true), refreshCatalog()]);
      } else {
        await refreshStoreSettings(false);
      }
      setAuthLoading(false);
    }
    loadData();
  }, [refreshCatalog, refreshStoreSettings]);

  useEffect(() => {
    document.title = "HisabKitab";
  }, []);

  const setAuthData = (token, role) => {
    setAuth({ token, role });
    if (token) {
      refreshStoreSettings(true);
      refreshCatalog();
    } else {
      setCategories([]);
      setItemsData([]);
      setCardItems([]);
      refreshStoreSettings(false);
    }
  };

  const addToCart = (item) => {
    const catalogItem = itemsData.find((i) => i.itemId === item.itemId) || item;
    const availableStock = catalogItem.stockQuantity ?? Infinity;
    if (availableStock <= 0) {
      toast.error(`${item.name} is out of stock`);
      return false;
    }

    const existingItem = CardItems.find((cartItem) => cartItem.itemId === item.itemId);
    if (existingItem) {
      if (existingItem.quantity + 1 > availableStock) {
        toast.error(`Only ${availableStock} units of ${item.name} in stock`);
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
          gstRate: catalogItem.gstRate ?? item.gstRate ?? 5.0,
          stockQuantity: availableStock,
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
    const availableStock = catalogItem?.stockQuantity ?? Infinity;
    if (newQuantity > availableStock) {
      toast.error(`Only ${availableStock} units available in stock`);
      return;
    }
    setCardItems(
      CardItems.map((cartItem) =>
        cartItem.itemId === itemId ? { ...cartItem, quantity: newQuantity } : cartItem
      )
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

  const parkCurrentBill = (customerName, mobileNumber) => {
    if (CardItems.length === 0) {
      toast.error("Cart is empty — nothing to hold");
      return false;
    }
    const total = CardItems.reduce((sum, i) => sum + i.price * i.quantity, 0);
    const bill = {
      id: `HOLD-${Date.now()}`,
      customerName: customerName || "Walk-in Customer",
      mobileNumber: mobileNumber || "",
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
    itemsData,
    setItemsData,
    refreshCatalog,
    addToCart,
    addItemsToCart,
    CardItems,
    removeFromCart,
    updateQuantity,
    updateCartLine,
    clearCart,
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
