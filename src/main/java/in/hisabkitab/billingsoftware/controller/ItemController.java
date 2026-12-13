package in.hisabkitab.billingsoftware.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.io.BulkImportResponse;
import in.hisabkitab.billingsoftware.io.ItemRequest;
import in.hisabkitab.billingsoftware.io.ItemResponse;
import in.hisabkitab.billingsoftware.service.AiCopilotService;
import in.hisabkitab.billingsoftware.service.ItemService;
import in.hisabkitab.billingsoftware.service.StockMovementService;
import in.hisabkitab.billingsoftware.service.InventoryLotService;
import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.InventoryLotEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class ItemController {
    private final ItemService itemService;
    private final AiCopilotService aiCopilotService;
    private final StockMovementService stockMovementService;
    private final InventoryLotService inventoryLotService;
    private final ObjectMapper objectMapper;

    @PostMapping("/admin/items")
    @ResponseStatus(HttpStatus.CREATED)
    public ItemResponse addItem(@RequestPart("item") String itemString,
                                @RequestPart(value = "file", required = false) MultipartFile file) {
        try {
            ItemRequest itemRequest = objectMapper.readValue(itemString, ItemRequest.class);
            return itemService.add(itemRequest, file);
        } catch (JsonProcessingException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Error occurred while processing the JSON", ex);
        }
    }

    @PutMapping("/admin/items/{itemId}")
    public ItemResponse updateItem(
            @PathVariable String itemId,
            @RequestPart("item") String itemString,
            @RequestPart(value = "file", required = false) MultipartFile file) {
        try {
            ItemRequest itemRequest = objectMapper.readValue(itemString, ItemRequest.class);
            return itemService.updateItem(itemId, itemRequest, file);
        } catch (JsonProcessingException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Error occurred while processing the JSON", ex);
        }
    }

    @GetMapping("/items")
    public List<ItemResponse> readItems() {
        return itemService.fetchItems();
    }

    @GetMapping("/admin/items/archived")
    public List<ItemResponse> readArchivedItems() {
        return itemService.fetchArchivedItems();
    }

    @PostMapping("/admin/items/{itemId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restoreItem(@PathVariable String itemId) {
        itemService.restoreItem(itemId);
    }

    @GetMapping("/admin/stock-movements")
    public List<in.hisabkitab.billingsoftware.entity.StockMovementEntity> stockMovements(
            @RequestParam(required = false) String itemId,
            @RequestParam(defaultValue = "200") int limit) {
        return stockMovementService.recent(itemId, limit);
    }

    @GetMapping("/admin/items/{itemId}/lots")
    public List<InventoryLotEntity> inventoryLots(@PathVariable String itemId) {
        return inventoryLotService.listLots(StoreContext.getStoreId(), itemId);
    }

    @GetMapping("/items/low-stock")
    public List<ItemResponse> getLowStockItems() {
        return itemService.fetchLowStockItems();
    }

    @GetMapping("/items/expiring")
    public List<ItemResponse> getExpiringItems(@RequestParam(defaultValue = "30") int days) {
        return itemService.fetchExpiringItems(days);
    }

    @GetMapping("/items/sku/{sku}")
    public ItemResponse getItemBySku(@PathVariable String sku) {
        return itemService.findBySku(sku);
    }

    @PatchMapping("/admin/items/{itemId}/stock")
    public ItemResponse updateStock(@PathVariable String itemId,
                                    @RequestBody Map<String, Integer> body) {
        return itemService.updateStock(
                itemId,
                body.get("stockQuantity"),
                body.get("lowStockThreshold"));
    }

    @PostMapping("/admin/items/bulk-import")
    public BulkImportResponse bulkImport(@RequestPart("file") MultipartFile file) {
        return itemService.bulkImportCsv(file);
    }

    @PostMapping("/admin/items/ai-autofill")
    public Map<String, Object> aiAutofillItem(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "name", required = false) String itemName,
            @RequestParam(value = "categoryName", required = false) String categoryName,
            @RequestParam(value = "language", required = false) String language) {
        return aiCopilotService.autofillItem(file, itemName, categoryName, language);
    }

    @DeleteMapping("/admin/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@PathVariable String itemId) {
        itemService.deleteItems(itemId);
    }

    @DeleteMapping("/admin/items/{itemId}/permanent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void permanentlyDeleteItem(@PathVariable String itemId) {
        itemService.permanentlyDeleteArchivedItem(itemId);
    }

    @PostMapping("/admin/items/generate-missing-images")
    public Map<String, Integer> generateMissingImages() {
        return Map.of("updatedCount", itemService.generateMissingImages());
    }
}
