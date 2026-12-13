package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.CategoryEntity;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.BulkImportResponse;
import in.hisabkitab.billingsoftware.io.ItemRequest;
import in.hisabkitab.billingsoftware.io.ItemResponse;
import in.hisabkitab.billingsoftware.io.StockReceiptLine;
import in.hisabkitab.billingsoftware.repository.CategoryRepository;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.service.AuditLogService;
import in.hisabkitab.billingsoftware.service.ImageResolverService;
import in.hisabkitab.billingsoftware.service.ItemService;
import in.hisabkitab.billingsoftware.service.InventoryLotService;
import in.hisabkitab.billingsoftware.service.StockMovementService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ItemServiceImpl implements ItemService {
    private final CategoryRepository categoryRepository;
    private final ItemRepository itemRepository;
    private final AuditLogService auditLogService;
    private final ImageResolverService imageResolverService;
    private final StockMovementService stockMovementService;
    private final InventoryLotService inventoryLotService;

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Override
    @Transactional
    public ItemResponse add(ItemRequest request, MultipartFile file) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BusinessException("Item name is required");
        }
        if (request.getPrice() == null || request.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("Item price must be greater than zero");
        }
        if (request.getStockQuantity() != null && request.getStockQuantity() < 0) {
            throw new BusinessException("Stock quantity cannot be negative");
        }
        if (request.getPurchaseCost() != null && request.getPurchaseCost().signum() < 0) {
            throw new BusinessException("Purchase cost cannot be negative");
        }
        try {
            String storeId = StoreContext.getStoreId();
            CategoryEntity existingCategory = categoryRepository.findByCategoryIdAndStoreId(request.getCategoryId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + request.getCategoryId()));

            boolean aiSuggestedSku = Boolean.TRUE.equals(request.getSkuSuggestedByAi());
            String sku = (request.getSku() != null && !request.getSku().isBlank())
                    ? request.getSku().trim().toUpperCase()
                    : generateSku(storeId);

            if (aiSuggestedSku) {
                sku = sku.replaceAll("[^A-Z0-9-]", "");
                if (sku.length() > 32) {
                    sku = sku.substring(0, 32);
                }
                if (sku.isBlank() || itemRepository.findByStoreIdAndSkuIgnoreCase(storeId, sku).isPresent()) {
                    sku = generateSku(storeId);
                }
            } else if (itemRepository.findByStoreIdAndSkuIgnoreCase(storeId, sku).isPresent()) {
                throw new BusinessException("SKU already exists: " + sku);
            }

            String imgUrl = file == null || file.isEmpty()
                    ? imageResolverService.resolveItemImageUrl(request.getName(), existingCategory.getName())
                    : saveImageLocally(file, storeId);

            ItemEntity newItem = ItemEntity.builder()
                    .storeId(storeId)
                    .itemId(UUID.randomUUID().toString())
                    .name(request.getName().trim())
                    .description(request.getDescription())
                    .price(request.getPrice())
                    .purchaseCost(request.getPurchaseCost())
                    .sku(sku)
                    .hsnCode(normalizeHsn(request.getHsnCode()))
                    .batchNumber(normalizeOptionalText(request.getBatchNumber(), 64))
                    .expiryDate(request.getExpiryDate())
                    .baseUnit(normalizeUnit(request.getBaseUnit(), "pcs"))
                    .packUnit(normalizeOptionalText(request.getPackUnit(), 24))
                    .unitsPerPack(request.getUnitsPerPack() != null && request.getUnitsPerPack() > 1 ? request.getUnitsPerPack() : 1)
                    .stockQuantity(request.getStockQuantity() != null ? request.getStockQuantity() : 20)
                    .lowStockThreshold(request.getLowStockThreshold() != null ? request.getLowStockThreshold() : 5)
                    .gstRate(request.getGstRate() != null ? request.getGstRate() : 5.0)
                    .category(existingCategory)
                    .imgUrl(imgUrl)
                    .build();

            newItem = itemRepository.save(newItem);
            int openingStock = newItem.getStockQuantity() != null ? newItem.getStockQuantity() : 0;
            inventoryLotService.receive(newItem, newItem.getBatchNumber(), newItem.getExpiryDate(), openingStock,
                    newItem.getPurchaseCost(), "ITEM_CREATE", "OPENING_STOCK");
            auditLogService.log("CREATE_ITEM", "ITEM", newItem.getItemId(),
                    "Added item '" + newItem.getName() + "' SKU=" + newItem.getSku() + " stock=" + newItem.getStockQuantity());

            return convertToResponse(newItem);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Error occurred while saving file", e);
        }
    }

    private String saveImageLocally(MultipartFile file, String storeId) throws IOException {
        if (file == null || file.isEmpty()) {
            return "";
        }
        String ext = StringUtils.getFilenameExtension(file.getOriginalFilename());
        String fileName = UUID.randomUUID() + (ext != null && !ext.isBlank() ? "." + ext : ".png");
        String safeStore = (storeId == null || storeId.isBlank()) ? StoreContext.DEFAULT_STORE_ID : storeId.replaceAll("[^a-zA-Z0-9_-]", "");
        Path uploadPath = Paths.get("uploads", safeStore).toAbsolutePath().normalize();
        Files.createDirectories(uploadPath);
        Path targetLocation = uploadPath.resolve(fileName);
        Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);
        return appBaseUrl + "/uploads/" + safeStore + "/" + fileName;
    }

    private String normalizeHsn(String hsnCode) {
        if (hsnCode == null || hsnCode.isBlank()) return null;
        String clean = hsnCode.trim().replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        return clean.length() > 16 ? clean.substring(0, 16) : (clean.isEmpty() ? null : clean);
    }

    private String generateSku(String storeId) {
        String sku;
        do {
            sku = "SKU-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        } while (itemRepository.findByStoreIdAndSkuIgnoreCase(storeId, sku).isPresent());
        return sku;
    }

    public ItemResponse convertToResponse(ItemEntity item) {
        int stock = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
        int threshold = item.getLowStockThreshold() != null ? item.getLowStockThreshold() : 5;
        Long daysToExpiry = null;
        String expiryStatus = null;
        if (item.getExpiryDate() != null) {
            daysToExpiry = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), item.getExpiryDate());
            if (daysToExpiry < 0) {
                expiryStatus = "EXPIRED";
            } else if (daysToExpiry <= 30) {
                expiryStatus = "EXPIRING_SOON";
            } else {
                expiryStatus = "OK";
            }
        }
        return ItemResponse.builder()
                .itemId(item.getItemId())
                .name(item.getName())
                .description(item.getDescription())
                .price(item.getPrice())
                .purchaseCost(item.getPurchaseCost())
                .imgUrl(item.getImgUrl())
                .sku(item.getSku())
                .hsnCode(item.getHsnCode())
                .batchNumber(item.getBatchNumber())
                .expiryDate(item.getExpiryDate())
                .daysToExpiry(daysToExpiry)
                .expiryStatus(expiryStatus)
                .baseUnit(item.getBaseUnit() != null && !item.getBaseUnit().isBlank() ? item.getBaseUnit() : "pcs")
                .packUnit(item.getPackUnit())
                .unitsPerPack(item.getUnitsPerPack() != null && item.getUnitsPerPack() > 1 ? item.getUnitsPerPack() : 1)
                .stockQuantity(stock)
                .lowStockThreshold(threshold)
                .gstRate(item.getGstRate() != null ? item.getGstRate() : 5.0)
                .lowStock(stock <= threshold)
                .categoryName(item.getCategory() != null ? item.getCategory().getName() : null)
                .categoryId(item.getCategory() != null ? item.getCategory().getCategoryId() : null)
                .createdAt(item.getCreatedAt())
                .updatedAt(item.getUpdatedAt())
                .build();
    }

    @Override
    @Transactional
    public ItemResponse updateItem(String itemId, ItemRequest request, MultipartFile file) {
        String storeId = StoreContext.getStoreId();
        ItemEntity item = itemRepository.findByItemIdAndStoreId(itemId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + itemId));

        if (request.getName() != null && !request.getName().isBlank()) {
            item.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            item.setDescription(request.getDescription());
        }
        if (request.getPrice() != null) {
            if (request.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("Item price must be greater than zero");
            }
            item.setPrice(request.getPrice());
        }
        if (request.getPurchaseCost() != null) {
            if (request.getPurchaseCost().signum() < 0) {
                throw new BusinessException("Purchase cost cannot be negative");
            }
            item.setPurchaseCost(request.getPurchaseCost());
        }
        if (request.getStockQuantity() != null) {
            if (request.getStockQuantity() < 0) {
                throw new BusinessException("Stock quantity cannot be negative");
            }
            inventoryLotService.reconcileAggregateStock(item, request.getStockQuantity(), "ITEM_UPDATE");
            item.setStockQuantity(request.getStockQuantity());
        }
        if (request.getLowStockThreshold() != null && request.getLowStockThreshold() >= 0) {
            item.setLowStockThreshold(request.getLowStockThreshold());
        }
        if (request.getGstRate() != null && request.getGstRate() >= 0) {
            item.setGstRate(request.getGstRate());
        }
        if (request.getHsnCode() != null) {
            item.setHsnCode(normalizeHsn(request.getHsnCode()));
        }
        if (request.getBatchNumber() != null) {
            item.setBatchNumber(normalizeOptionalText(request.getBatchNumber(), 64));
        }
        if (request.getExpiryDate() != null) {
            item.setExpiryDate(request.getExpiryDate());
        }
        if (request.getBaseUnit() != null) {
            item.setBaseUnit(normalizeUnit(request.getBaseUnit(), "pcs"));
        }
        if (request.getPackUnit() != null) {
            item.setPackUnit(normalizeOptionalText(request.getPackUnit(), 24));
        }
        if (request.getUnitsPerPack() != null) {
            item.setUnitsPerPack(request.getUnitsPerPack() > 1 ? request.getUnitsPerPack() : 1);
        }
        if (request.getCategoryId() != null && !request.getCategoryId().isBlank()) {
            CategoryEntity cat = categoryRepository.findByCategoryIdAndStoreId(request.getCategoryId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + request.getCategoryId()));
            item.setCategory(cat);
        }

        try {
            if (file != null && !file.isEmpty()) {
                item.setImgUrl(saveImageLocally(file, storeId));
            } else if (item.getImgUrl() == null || item.getImgUrl().isBlank() || item.getImgUrl().contains("/auto-")) {
                String catName = item.getCategory() != null ? item.getCategory().getName() : "";
                item.setImgUrl(imageResolverService.resolveItemImageUrl(item.getName(), catName));
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error saving item image", e);
        }

        item = itemRepository.save(item);
        auditLogService.log("UPDATE_ITEM", "ITEM", itemId,
                "Updated item '" + item.getName() + "' price=₹" + item.getPrice() + " stock=" + item.getStockQuantity());
        return convertToResponse(item);
    }

    @Override
    @Transactional
    public List<ItemResponse> fetchItems() {
        String storeId = StoreContext.getStoreId();
        List<ItemEntity> items = itemRepository.findActiveItemsByStoreId(storeId);
        for (ItemEntity item : items) {
            if (item.getSku() == null || item.getSku().isBlank()) {
                item.setSku(generateSku(storeId));
                itemRepository.save(item);
            }
        }
        return items.stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void deleteItems(String itemId) {
        archiveItem(itemId, false);
    }

    @Override
    @Transactional
    public void archiveCategoryItem(String itemId) {
        archiveItem(itemId, true);
    }

    private void archiveItem(String itemId, boolean archivedByCategory) {
        ItemEntity existingItem = itemRepository.findByItemIdAndStoreId(itemId, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + itemId));
        if (Boolean.TRUE.equals(existingItem.getArchived())) return;
        int stockBeforeArchive = existingItem.getStockQuantity() != null ? existingItem.getStockQuantity() : 0;
        existingItem.setArchived(true);
        existingItem.setArchivedByCategory(archivedByCategory);
        itemRepository.save(existingItem);
        auditLogService.log("ARCHIVE_ITEM", "ITEM", itemId,
                "Archived item '" + existingItem.getName() + "'" + (archivedByCategory ? " with its category" : ""));
        stockMovementService.record(itemId, existingItem.getName(), "ARCHIVE", -stockBeforeArchive,
                stockBeforeArchive, 0, archivedByCategory ? "CATEGORY_ARCHIVE" : "ITEM_ARCHIVE");
    }

    @Override
    @Transactional
    public void restoreItem(String itemId) {
        ItemEntity item = itemRepository.findArchivedByItemIdAndStoreId(StoreContext.getStoreId(), itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Archived item not found: " + itemId));
        if (Boolean.TRUE.equals(item.getCategory().getArchived())) {
            throw new BusinessException("Restore the archived category before restoring this product");
        }
        item.setArchived(false);
        item.setArchivedByCategory(false);
        itemRepository.save(item);
        auditLogService.log("RESTORE_ITEM", "ITEM", itemId, "Restored item '" + item.getName() + "'");
        int stock = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
        stockMovementService.record(itemId, item.getName(), "RESTORE", stock, 0, stock, "ITEM_RESTORE");
    }

    @Override
    @Transactional
    public void permanentlyDeleteArchivedItem(String itemId) {
        ItemEntity item = itemRepository.findArchivedByItemIdAndStoreId(StoreContext.getStoreId(), itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Archived item not found: " + itemId));
        itemRepository.delete(item);
        auditLogService.log("PERMANENT_DELETE_ITEM", "ITEM", itemId,
                "Permanently deleted archived item '" + item.getName() + "'");
    }

    @Override
    @Transactional
    public int generateMissingImages() {
        String storeId = StoreContext.getStoreId();
        List<ItemEntity> items = itemRepository.findActiveItemsByStoreId(storeId);
        int updated = 0;
        for (ItemEntity item : items) {
            String url = item.getImgUrl();
            if (url == null || url.isBlank() || url.endsWith("auto-product-generic.svg")) {
                String categoryName = item.getCategory() != null ? item.getCategory().getName() : "";
                String resolved = imageResolverService.resolveItemImageUrl(item.getName(), categoryName);
                if (resolved != null && !resolved.isBlank()) {
                    item.setImgUrl(resolved);
                    itemRepository.save(item);
                    updated++;
                }
            }
        }
        return updated;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItemResponse> fetchArchivedItems() {
        return itemRepository.findArchivedItemsByStoreId(StoreContext.getStoreId())
                .stream().map(this::convertToResponse).toList();
    }

    @Override
    @Transactional
    public ItemResponse updateStock(String itemId, Integer stockQuantity, Integer lowStockThreshold) {
        ItemEntity item = itemRepository.findByItemIdAndStoreIdForUpdate(itemId, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + itemId));

        int oldStock = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
        if (stockQuantity != null) {
            if (stockQuantity < 0) {
                throw new BusinessException("Stock quantity cannot be negative");
            }
            inventoryLotService.reconcileAggregateStock(item, stockQuantity, "MANUAL_ADJUSTMENT");
            item.setStockQuantity(stockQuantity);
        }
        if (lowStockThreshold != null) {
            if (lowStockThreshold < 0) {
                throw new BusinessException("Low stock threshold cannot be negative");
            }
            item.setLowStockThreshold(lowStockThreshold);
        }

        item = itemRepository.save(item);
        int newStock = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
        auditLogService.log("RESTOCK_ITEM", "ITEM", itemId,
                "Updated stock for '" + item.getName() + "' to " + item.getStockQuantity());
        return convertToResponse(item);
    }

    @Override
    @Transactional
    public List<ItemResponse> receiveStock(List<StockReceiptLine> lines) {
        return receiveStock(lines, "SUPPLIER_RECEIPT", "INVOICE");
    }

    @Override
    @Transactional
    public List<ItemResponse> receiveStock(List<StockReceiptLine> lines, String movementType, String reference) {
        if (lines == null || lines.isEmpty()) {
            throw new BusinessException("Add at least one invoice line before receiving stock");
        }
        List<ItemEntity> updatedItems = new ArrayList<>();
        for (StockReceiptLine line : lines) {
            if (line == null || line.getItemId() == null || line.getItemId().isBlank()) {
                throw new BusinessException("Every received line must match a catalog item");
            }
            if (line.getQuantity() == null || line.getQuantity() <= 0) {
                throw new BusinessException("Received quantities must be greater than zero");
            }
            if (line.getUnitCost() != null && line.getUnitCost().signum() < 0) {
                throw new BusinessException("Purchase costs cannot be negative");
            }
            String storeId = StoreContext.getStoreId();
            ItemEntity item = itemRepository.findByItemIdAndStoreIdForUpdate(line.getItemId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + line.getItemId()));
            if (Boolean.TRUE.equals(item.getArchived())) {
                throw new BusinessException("Restore archived product '" + item.getName() + "' before receiving stock");
            }
            int oldQuantity = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
            int receivedQuantity = line.getQuantity();
            item.setStockQuantity(Math.addExact(oldQuantity, receivedQuantity));

            if (line.getUnitCost() != null) {
                item.setPurchaseCost(line.getUnitCost());
            }

            item = itemRepository.save(item);
            inventoryLotService.receive(item, line.getBatchNumber(), line.getExpiryDate(), receivedQuantity,
                    line.getUnitCost(), reference, movementType);
            updatedItems.add(item);
            auditLogService.log("RECEIVE_STOCK", "ITEM", item.getItemId(),
                    "Received " + receivedQuantity + " units of '" + item.getName() + "' from invoice");
        }
        return updatedItems.stream().map(this::convertToResponse).toList();
    }

    @Override
    public List<ItemResponse> fetchLowStockItems() {
        return itemRepository.findActiveLowStockItemsByStoreId(StoreContext.getStoreId())
                .stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Override
    public ItemResponse findBySku(String sku) {
        ItemEntity item = itemRepository.findActiveByStoreIdAndSku(StoreContext.getStoreId(), sku.trim())
                .orElseThrow(() -> new ResourceNotFoundException("No item found for SKU: " + sku));
        return convertToResponse(item);
    }

    @Override
    @Transactional
    public BulkImportResponse bulkImportCsv(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("CSV file is empty");
        }
        String storeId = StoreContext.getStoreId();
        int imported = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            int rowNum = 0;
            while ((line = reader.readLine()) != null) {
                rowNum++;
                if (line.isBlank()) {
                    continue;
                }
                if (rowNum == 1 && line.toLowerCase().startsWith("name,")) {
                    continue;
                }
                String[] cols = line.split(",", -1);
                if (cols.length < 4) {
                    skipped++;
                    errors.add("Row " + rowNum + ": expected at least 4 columns (name,description,price,categoryName)");
                    continue;
                }
                try {
                    String name = cols[0].trim();
                    String description = cols[1].trim();
                    BigDecimal price = new BigDecimal(cols[2].trim());
                    String categoryName = cols[3].trim();
                    int stock = cols.length > 4 && !cols[4].isBlank() ? Integer.parseInt(cols[4].trim()) : 20;
                    int threshold = cols.length > 5 && !cols[5].isBlank() ? Integer.parseInt(cols[5].trim()) : 5;
                    String sku = cols.length > 6 && !cols[6].isBlank() ? cols[6].trim().toUpperCase() : generateSku(storeId);
                    double gstRate = cols.length > 7 && !cols[7].isBlank() ? Double.parseDouble(cols[7].trim()) : 5.0;
                    BigDecimal purchaseCost = cols.length > 8 && !cols[8].isBlank() ? new BigDecimal(cols[8].trim()) : null;
                    if (purchaseCost != null && purchaseCost.signum() < 0) {
                        throw new BusinessException("Purchase cost cannot be negative");
                    }

                    CategoryEntity category = categoryRepository.findActiveCategoriesByStoreId(storeId).stream()
                            .filter(c -> c.getName().equalsIgnoreCase(categoryName)
                                    || c.getCategoryId().equalsIgnoreCase(categoryName))
                            .findFirst()
                            .orElseThrow(() -> new BusinessException("Category not found: " + categoryName));

                    if (itemRepository.findByStoreIdAndSkuIgnoreCase(storeId, sku).isPresent()) {
                        skipped++;
                        errors.add("Row " + rowNum + ": duplicate SKU " + sku);
                        continue;
                    }

                    String autoImg = imageResolverService.resolveItemImageUrl(name, category.getName());
                    ItemEntity entity = ItemEntity.builder()
                            .storeId(storeId)
                            .itemId(UUID.randomUUID().toString())
                            .name(name)
                            .description(description)
                            .price(price)
                            .purchaseCost(purchaseCost)
                            .category(category)
                            .stockQuantity(Math.max(0, stock))
                            .lowStockThreshold(Math.max(0, threshold))
                            .sku(sku)
                            .gstRate(gstRate)
                            .imgUrl(autoImg)
                            .build();
                    entity = itemRepository.save(entity);
                    inventoryLotService.receive(entity, null, null, Math.max(0, stock), purchaseCost,
                            "CSV_IMPORT", "OPENING_STOCK");
                    imported++;
                } catch (Exception ex) {
                    skipped++;
                    errors.add("Row " + rowNum + ": " + ex.getMessage());
                }
            }
        } catch (IOException e) {
            throw new BusinessException("Failed to read CSV file: " + e.getMessage());
        }

        auditLogService.log("BULK_IMPORT_ITEMS", "ITEM", "CSV",
                "Imported " + imported + " items, skipped " + skipped);

        return BulkImportResponse.builder()
                .importedCount(imported)
                .skippedCount(skipped)
                .errors(errors)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItemResponse> fetchExpiringItems(int days) {
        int horizon = Math.max(0, Math.min(days, 365));
        java.time.LocalDate cutoff = java.time.LocalDate.now().plusDays(horizon);
        String storeId = StoreContext.getStoreId();
        List<ItemResponse> expiringLots = new ArrayList<>();
        for (ItemEntity item : itemRepository.findActiveItemsByStoreId(storeId)) {
            for (var lot : inventoryLotService.listLots(storeId, item.getItemId())) {
                if (lot.getQuantity() == null || lot.getQuantity() <= 0 || lot.getExpiryDate() == null
                        || lot.getExpiryDate().isAfter(cutoff)) continue;
                long daysToExpiry = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), lot.getExpiryDate());
                ItemResponse response = convertToResponse(item);
                response.setBatchNumber(lot.getBatchNumber());
                response.setExpiryDate(lot.getExpiryDate());
                response.setStockQuantity(lot.getQuantity());
                response.setDaysToExpiry(daysToExpiry);
                response.setExpiryStatus(daysToExpiry < 0 ? "EXPIRED" : daysToExpiry <= 30 ? "EXPIRING_SOON" : "OK");
                expiringLots.add(response);
            }
        }
        return expiringLots.stream().sorted(java.util.Comparator.comparing(ItemResponse::getExpiryDate)).toList();
    }

    private String normalizeOptionalText(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    private String normalizeUnit(String raw, String fallback) {
        String val = normalizeOptionalText(raw, 24);
        return val != null ? val : fallback;
    }
}
