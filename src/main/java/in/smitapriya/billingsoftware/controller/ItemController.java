package in.smitapriya.billingsoftware.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.smitapriya.billingsoftware.io.BulkImportResponse;
import in.smitapriya.billingsoftware.io.ItemRequest;
import in.smitapriya.billingsoftware.io.ItemResponse;
import in.smitapriya.billingsoftware.service.AiCopilotService;
import in.smitapriya.billingsoftware.service.ItemService;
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

    @PostMapping("/admin/items")
    @ResponseStatus(HttpStatus.CREATED)
    public ItemResponse addItem(@RequestPart("item") String itemString,
                                @RequestPart(value = "file", required = false) MultipartFile file) {
        ObjectMapper objectMapper = new ObjectMapper();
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
        ObjectMapper objectMapper = new ObjectMapper();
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

    @GetMapping("/items/low-stock")
    public List<ItemResponse> getLowStockItems() {
        return itemService.fetchLowStockItems();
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
}
