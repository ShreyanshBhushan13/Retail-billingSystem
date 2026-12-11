package in.hisabkitab.billingsoftware.service.impl;


import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.CategoryEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.CategoryRequest;
import in.hisabkitab.billingsoftware.io.CategoryResponse;
import in.hisabkitab.billingsoftware.repository.CategoryRepository;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.service.CategoryService;
import in.hisabkitab.billingsoftware.service.ImageResolverService;
import in.hisabkitab.billingsoftware.service.ItemService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {
    private final CategoryRepository categoryRepository;
    private final ItemRepository itemRepository;
    private final ItemService itemService;
    private final ImageResolverService imageResolverService;

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Override
    public CategoryResponse add(CategoryRequest request, MultipartFile file) {
        String storeId = StoreContext.getStoreId();
        String imgUrl = (file != null && !file.isEmpty())
                ? saveCategoryImage(storeId, file)
                : imageResolverService.resolveCategoryImageUrl(request.getName());

        CategoryEntity newCategory = convertToEntity(request);
        newCategory.setStoreId(storeId);
        newCategory.setImgUrl(imgUrl);
        newCategory = categoryRepository.save(newCategory);
        return convertToResponse(newCategory);
    }

    @Override
    @Transactional
    public CategoryResponse update(String categoryId, CategoryRequest request, MultipartFile file) {
        String storeId = StoreContext.getStoreId();
        CategoryEntity existing = categoryRepository.findByCategoryIdAndStoreId(categoryId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        if (request.getName() != null && !request.getName().isBlank()) {
            existing.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            existing.setDescription(request.getDescription().trim());
        }
        if (request.getBgColor() != null && !request.getBgColor().isBlank()) {
            existing.setBgColor(request.getBgColor().trim());
        }
        if (file != null && !file.isEmpty()) {
            existing.setImgUrl(saveCategoryImage(storeId, file));
        } else if (request.getImgUrl() != null && request.getImgUrl().isBlank()) {
            existing.setImgUrl("");
        }
        existing = categoryRepository.save(existing);
        return convertToResponse(existing);
    }

    private String saveCategoryImage(String storeId, MultipartFile file) {
        try {
            String ext = StringUtils.getFilenameExtension(file.getOriginalFilename());
            String fileName = UUID.randomUUID() + (ext != null && !ext.isBlank() ? "." + ext : ".png");
            Path uploadPath = Paths.get("uploads", storeId).toAbsolutePath().normalize();
            Files.createDirectories(uploadPath);
            Path targetLocation = uploadPath.resolve(fileName);
            Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);
            return appBaseUrl + "/uploads/" + storeId + "/" + fileName;
        } catch (IOException e) {
            throw new BusinessException("File upload failed: " + e.getMessage());
        }
    }

    //it gives a list of all response like how many item you add in a cart
    @Override
    public List<CategoryResponse> read() {
        return categoryRepository.findActiveCategoriesByStoreId(StoreContext.getStoreId())
                .stream()
                .map(categoryEntity -> convertToResponse(categoryEntity))
                .collect(Collectors.toList());
    }

    @Override
    public List<CategoryResponse> readArchived() {
        return categoryRepository.findArchivedCategoriesByStoreId(StoreContext.getStoreId()).stream()
                .map(this::convertToResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void delete(String categoryId) {
        CategoryEntity existingCategory = categoryRepository.findByCategoryIdAndStoreId(categoryId, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        if (Boolean.TRUE.equals(existingCategory.getArchived())) return;
        itemRepository.findActiveByCategoryId(existingCategory.getId())
                .forEach(item -> itemService.archiveCategoryItem(item.getItemId()));
        existingCategory.setArchived(true);
        categoryRepository.save(existingCategory);
    }

    @Override
    @Transactional
    public void permanentlyDeleteArchived(String categoryId) {
        CategoryEntity category = categoryRepository.findByCategoryIdAndStoreId(categoryId, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        if (!Boolean.TRUE.equals(category.getArchived())) {
            throw new BusinessException("Archive the category before permanently deleting it");
        }
        itemRepository.permanentlyDeleteByCategoryIdAndStoreId(category.getId(), StoreContext.getStoreId());
        categoryRepository.delete(category);
    }

    @Override
    @Transactional
    public void restore(String categoryId) {
        CategoryEntity category = categoryRepository.findByCategoryIdAndStoreId(categoryId, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        if (!Boolean.TRUE.equals(category.getArchived())) return;
        category.setArchived(false);
        categoryRepository.save(category);
        itemRepository.findAllByCategoryId(category.getId()).stream()
                .filter(item -> Boolean.TRUE.equals(item.getArchivedByCategory()))
                .forEach(item -> itemService.restoreItem(item.getItemId()));
    }

    @Override
    @Transactional
    public int generateMissingImages() {
        String storeId = StoreContext.getStoreId();
        List<CategoryEntity> categories = categoryRepository.findActiveCategoriesByStoreId(storeId);
        int updated = 0;
        for (CategoryEntity category : categories) {
            String url = category.getImgUrl();
            if (url == null || url.isBlank()) {
                String resolved = imageResolverService.resolveCategoryImageUrl(category.getName());
                if (resolved != null && !resolved.isBlank()) {
                    category.setImgUrl(resolved);
                    categoryRepository.save(category);
                    updated++;
                }
            }
        }
        return updated;
    }

    private CategoryResponse convertToResponse(CategoryEntity newCategory) {
       Integer itemsCount = Boolean.TRUE.equals(newCategory.getArchived())
               ? itemRepository.countByCategoryId(newCategory.getId())
               : itemRepository.countActiveByCategoryId(newCategory.getId());

        return CategoryResponse.builder()
                .categoryId(newCategory.getCategoryId())
                .name(newCategory.getName())
                .description(newCategory.getDescription())
                .bgColor(newCategory.getBgColor())
                .imgUrl(newCategory.getImgUrl())
                .createdAt(newCategory.getCreatedAt())
                .updatedAt(newCategory.getUpdatedAt())
                .items(itemsCount)
                .build();

    }

    private CategoryEntity convertToEntity(CategoryRequest request) {
        return CategoryEntity.builder()
                .categoryId(UUID.randomUUID().toString())
                .name(request.getName())
                .description(request.getDescription())
                .bgColor(request.getBgColor())
                .build();
    }
}
