package in.smitapriya.billingsoftware.service.impl;

import in.smitapriya.billingsoftware.entity.CategoryEntity;
import in.smitapriya.billingsoftware.entity.ItemEntity;
import in.smitapriya.billingsoftware.exception.BusinessException;
import in.smitapriya.billingsoftware.exception.ResourceNotFoundException;
import in.smitapriya.billingsoftware.io.BulkImportResponse;
import in.smitapriya.billingsoftware.io.ItemRequest;
import in.smitapriya.billingsoftware.io.ItemResponse;
import in.smitapriya.billingsoftware.io.StockReceiptLine;
import in.smitapriya.billingsoftware.repository.CategoryRepository;
import in.smitapriya.billingsoftware.repository.ItemRepository;
import in.smitapriya.billingsoftware.service.AuditLogService;
import in.smitapriya.billingsoftware.service.ImageResolverService;
import in.smitapriya.billingsoftware.service.ItemService;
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

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Override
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
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Upload a product photo or use AI Autofill to generate one before saving.");
        }

        try {
            CategoryEntity existingCategory = categoryRepository.findByCategoryId(request.getCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + request.getCategoryId()));

            String imgUrl = saveImageLocally(file);

            boolean aiSuggestedSku = Boolean.TRUE.equals(request.getSkuSuggestedByAi());
            String sku = (request.getSku() != null && !request.getSku().isBlank())
                    ? request.getSku().trim().toUpperCase()
                    : generateSku();

            if (aiSuggestedSku) {
                sku = sku.replaceAll("[^A-Z0-9-]", "");
                if (sku.length() > 32) {
                    sku = sku.substring(0, 32);
                }
                if (sku.isBlank() || itemRepository.findBySkuIgnoreCase(sku).isPresent()) {
                    sku = generateSku();
                }
            } else if (itemRepository.findBySkuIgnoreCase(sku).isPresent()) {
                throw new BusinessException("SKU already exists: " + sku);
            }

            ItemEntity newItem = ItemEntity.builder()
                    .itemId(UUID.randomUUID().toString())
                    .name(request.getName().trim())
                    .description(request.getDescription())
                    .price(request.getPrice())
                    .purchaseCost(request.getPurchaseCost())
                    .sku(sku)
                    .stockQuantity(request.getStockQuantity() != null ? request.getStockQuantity() : 20)
                    .lowStockThreshold(request.getLowStockThreshold() != null ? request.getLowStockThreshold() : 5)
                    .gstRate(request.getGstRate() != null ? request.getGstRate() : 5.0)
                    .category(existingCategory)
                    .imgUrl(imgUrl)
                    .build();

            newItem = itemRepository.save(newItem);
            auditLogService.log("CREATE_ITEM", "ITEM", newItem.getItemId(),
                    "Added item '" + newItem.getName() + "' SKU=" + newItem.getSku() + " stock=" + newItem.getStockQuantity());

            return convertToResponse(newItem);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Error occurred while saving file", e);
        }
    }

    private String saveImageLocally(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return "";
        }
        String ext = StringUtils.getFilenameExtension(file.getOriginalFilename());
        String fileName = UUID.randomUUID() + (ext != null && !ext.isBlank() ? "." + ext : ".png");
        Path uploadPath = Paths.get("uploads").toAbsolutePath().normalize();
        Files.createDirectories(uploadPath);
        Path targetLocation = uploadPath.resolve(fileName);
        Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);
        return appBaseUrl + "/uploads/" + fileName;
    }

    private String generateSku() {
        String sku;
        do {
            sku = "SKU-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        } while (itemRepository.findBySkuIgnoreCase(sku).isPresent());
        return sku;
    }

    public ItemResponse convertToResponse(ItemEntity item) {
        int stock = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
        int threshold = item.getLowStockThreshold() != null ? item.getLowStockThreshold() : 5;
        return ItemResponse.builder()
                .itemId(item.getItemId())
                .name(item.getName())
                .description(item.getDescription())
                .price(item.getPrice())
                .purchaseCost(item.getPurchaseCost())
                .imgUrl(item.getImgUrl())
                .sku(item.getSku())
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
        ItemEntity item = itemRepository.findByItemId(itemId)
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
            item.setStockQuantity(request.getStockQuantity());
        }
        if (request.getLowStockThreshold() != null && request.getLowStockThreshold() >= 0) {
            item.setLowStockThreshold(request.getLowStockThreshold());
        }
        if (request.getGstRate() != null && request.getGstRate() >= 0) {
            item.setGstRate(request.getGstRate());
        }
        if (request.getCategoryId() != null && !request.getCategoryId().isBlank()) {
            CategoryEntity cat = categoryRepository.findByCategoryId(request.getCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + request.getCategoryId()));
            item.setCategory(cat);
        }

        try {
            if (file != null && !file.isEmpty()) {
                item.setImgUrl(saveImageLocally(file));
            } else if (item.getImgUrl() == null || item.getImgUrl().isBlank() || item.getImgUrl().contains("/auto-")) {
                String catName = item.getCategory() != null ? item.getCategory().getName() : "";
                String catImg = item.getCategory() != null ? item.getCategory().getImgUrl() : "";
                item.setImgUrl(imageResolverService.resolveItemImageUrl(item.getName(), catName, catImg));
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
        List<ItemEntity> items = itemRepository.findAll();
        for (ItemEntity item : items) {
            if (item.getSku() == null || item.getSku().isBlank()) {
                item.setSku(generateSku());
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
        ItemEntity existingItem = itemRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + itemId));

        String imgUrl = existingItem.getImgUrl();
        if (imgUrl != null && imgUrl.contains("/uploads/")) {
            String fileName = imgUrl.substring(imgUrl.lastIndexOf("/") + 1);
            if (!fileName.startsWith("auto-")) {
                Path filePath = Paths.get("uploads").toAbsolutePath().normalize().resolve(fileName);
                try {
                    Files.deleteIfExists(filePath);
                } catch (IOException e) {
                    throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to delete item image file");
                }
            }
        }

        itemRepository.delete(existingItem);
        auditLogService.log("DELETE_ITEM", "ITEM", itemId, "Deleted item '" + existingItem.getName() + "'");
    }

    @Override
    @Transactional
    public ItemResponse updateStock(String itemId, Integer stockQuantity, Integer lowStockThreshold) {
        ItemEntity item = itemRepository.findByItemId(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + itemId));

        if (stockQuantity != null) {
            if (stockQuantity < 0) {
                throw new BusinessException("Stock quantity cannot be negative");
            }
            item.setStockQuantity(stockQuantity);
        }
        if (lowStockThreshold != null) {
            if (lowStockThreshold < 0) {
                throw new BusinessException("Low stock threshold cannot be negative");
            }
            item.setLowStockThreshold(lowStockThreshold);
        }

        item = itemRepository.save(item);
        auditLogService.log("RESTOCK_ITEM", "ITEM", itemId,
                "Updated stock for '" + item.getName() + "' to " + item.getStockQuantity());
        return convertToResponse(item);
    }

    @Override
    @Transactional
    public List<ItemResponse> receiveStock(List<StockReceiptLine> lines) {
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
            ItemEntity item = itemRepository.findByItemId(line.getItemId())
                    .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + line.getItemId()));
            int oldQuantity = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
            int receivedQuantity = line.getQuantity();
            item.setStockQuantity(Math.addExact(oldQuantity, receivedQuantity));

            if (line.getUnitCost() != null) {
                item.setPurchaseCost(line.getUnitCost());
            }

            updatedItems.add(itemRepository.save(item));
            auditLogService.log("RECEIVE_STOCK", "ITEM", item.getItemId(),
                    "Received " + receivedQuantity + " units of '" + item.getName() + "' from invoice");
        }
        return updatedItems.stream().map(this::convertToResponse).toList();
    }

    @Override
    public List<ItemResponse> fetchLowStockItems() {
        return itemRepository.findLowStockItems()
                .stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Override
    public ItemResponse findBySku(String sku) {
        ItemEntity item = itemRepository.findBySkuIgnoreCase(sku.trim())
                .orElseThrow(() -> new ResourceNotFoundException("No item found for SKU: " + sku));
        return convertToResponse(item);
    }

    @Override
    @Transactional
    public BulkImportResponse bulkImportCsv(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("CSV file is empty");
        }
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
                    String sku = cols.length > 6 && !cols[6].isBlank() ? cols[6].trim().toUpperCase() : generateSku();
                    double gstRate = cols.length > 7 && !cols[7].isBlank() ? Double.parseDouble(cols[7].trim()) : 5.0;
                    BigDecimal purchaseCost = cols.length > 8 && !cols[8].isBlank() ? new BigDecimal(cols[8].trim()) : null;
                    if (purchaseCost != null && purchaseCost.signum() < 0) {
                        throw new BusinessException("Purchase cost cannot be negative");
                    }

                    CategoryEntity category = categoryRepository.findAll().stream()
                            .filter(c -> c.getName().equalsIgnoreCase(categoryName)
                                    || c.getCategoryId().equalsIgnoreCase(categoryName))
                            .findFirst()
                            .orElseThrow(() -> new BusinessException("Category not found: " + categoryName));

                    if (itemRepository.findBySkuIgnoreCase(sku).isPresent()) {
                        skipped++;
                        errors.add("Row " + rowNum + ": duplicate SKU " + sku);
                        continue;
                    }

                    String autoImg = imageResolverService.resolveItemImageUrl(name, category.getName(), category.getImgUrl());
                    ItemEntity entity = ItemEntity.builder()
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
                    itemRepository.save(entity);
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
}
