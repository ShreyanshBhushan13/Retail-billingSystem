package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.io.BulkImportResponse;
import in.hisabkitab.billingsoftware.io.ItemRequest;
import in.hisabkitab.billingsoftware.io.ItemResponse;
import in.hisabkitab.billingsoftware.io.StockReceiptLine;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface ItemService {
    ItemResponse add(ItemRequest request, MultipartFile file);
    ItemResponse updateItem(String itemId, ItemRequest request, MultipartFile file);
    List<ItemResponse> fetchItems();
    void deleteItems(String itemId);
    void permanentlyDeleteArchivedItem(String itemId);
    void archiveCategoryItem(String itemId);
    void restoreItem(String itemId);
    List<ItemResponse> fetchArchivedItems();
    int generateMissingImages();
    ItemResponse updateStock(String itemId, Integer stockQuantity, Integer lowStockThreshold);
    List<ItemResponse> receiveStock(List<StockReceiptLine> lines);
    List<ItemResponse> receiveStock(List<StockReceiptLine> lines, String movementType, String reference);
    List<ItemResponse> fetchLowStockItems();
    List<ItemResponse> fetchExpiringItems(int days);
    ItemResponse findBySku(String sku);
    BulkImportResponse bulkImportCsv(MultipartFile file);
}
