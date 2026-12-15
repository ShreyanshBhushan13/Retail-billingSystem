package in.hisabkitab.billingsoftware.Config;

public final class StoreContext {

    public static final String DEFAULT_STORE_ID = "store-default";
    public static final String DEFAULT_STORE_CODE = "RETAIL-01";
    public static final String DEFAULT_SHOP_TYPE = "GENERAL";

    private static final ThreadLocal<String> CURRENT_STORE_ID = new ThreadLocal<>();

    private StoreContext() {
    }

    public static void setStoreId(String storeId) {
        if (storeId == null || storeId.isBlank()) {
            CURRENT_STORE_ID.remove();
        } else {
            CURRENT_STORE_ID.set(storeId.trim());
        }
    }

    public static String getStoreId() {
        String id = CURRENT_STORE_ID.get();
        return (id == null || id.isBlank()) ? DEFAULT_STORE_ID : id;
    }

    public static String getActiveStoreId() {
        return CURRENT_STORE_ID.get();
    }

    public static void clear() {
        CURRENT_STORE_ID.remove();
    }
}
