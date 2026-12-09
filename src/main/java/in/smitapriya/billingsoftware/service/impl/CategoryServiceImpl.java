package in.smitapriya.billingsoftware.service.impl;


import in.smitapriya.billingsoftware.entity.CategoryEntity;
import in.smitapriya.billingsoftware.exception.BusinessException;
import in.smitapriya.billingsoftware.exception.ResourceNotFoundException;
import in.smitapriya.billingsoftware.io.CategoryRequest;
import in.smitapriya.billingsoftware.io.CategoryResponse;
import in.smitapriya.billingsoftware.repository.CategoryRepository;
import in.smitapriya.billingsoftware.repository.ItemRepository;
import in.smitapriya.billingsoftware.service.CategoryService;
import in.smitapriya.billingsoftware.service.FileUploadService;
import in.smitapriya.billingsoftware.service.ImageResolverService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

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
    private final FileUploadService fileUploadService;
    private final ItemRepository itemRepository;
    private final ImageResolverService imageResolverService;

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

//    @Override
//    public CategoryResponse add(CategoryRequest request, MultipartFile file) {
//        String imgUrl=fileUploadService.uploadFile(file); iye aws se upload krenege tab use hogi
//        CategoryEntity newCategory =convertToEntity(request);
//        newCategory.setImgUrl(imgUrl);
//        newCategory=categoryRepository.save(newCategory);
//        return convertToResponse(newCategory);
//
//    }

    @Override
    public CategoryResponse add(CategoryRequest request, MultipartFile file) {
        try {
            String imgUrl;
            if (file != null && !file.isEmpty()) {
                String ext = StringUtils.getFilenameExtension(file.getOriginalFilename());
                String fileName = UUID.randomUUID() + (ext != null && !ext.isBlank() ? "." + ext : ".png");
                Path uploadPath = Paths.get("uploads").toAbsolutePath().normalize();
                Files.createDirectories(uploadPath);
                Path targetLocation = uploadPath.resolve(fileName);
                Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);
                imgUrl = appBaseUrl + "/uploads/" + fileName;
            } else {
                imgUrl = imageResolverService.resolveCategoryImageUrl(request.getName(), request.getBgColor());
            }

            CategoryEntity newCategory = convertToEntity(request);
            newCategory.setImgUrl(imgUrl);
            newCategory = categoryRepository.save(newCategory);
            return convertToResponse(newCategory);

        } catch (IOException e) {
            throw new BusinessException("File upload failed: " + e.getMessage());
        }
    }

    //it gives a list of all response like how many item you add in a cart
    @Override
    public List<CategoryResponse> read() {
        return categoryRepository.findAll()
                .stream()
                .map(categoryEntity -> convertToResponse(categoryEntity))
                .collect(Collectors.toList());
    }

//    @Override
//    public void delete(String categoryId) {
//        CategoryEntity existingCategory = categoryRepository.findByCategoryId(categoryId)
//                 .orElseThrow(() -> new RuntimeException("Category not found: "+categoryId));
//        fileUploadService.deleteFile(existingCategory.getImgUrl());
//        categoryRepository.delete(existingCategory);
//    }

    @Override
    public void delete(String categoryId) {
        CategoryEntity existingCategory = categoryRepository.findByCategoryId(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found: " + categoryId));
        Integer itemCount = itemRepository.countByCategoryId(existingCategory.getId());
        if (itemCount != null && itemCount > 0) {
            throw new BusinessException("Cannot delete category '" + existingCategory.getName()
                    + "' because it still has " + itemCount + " item(s). Delete those items first.");
        }
        String imgUrl = existingCategory.getImgUrl();
        if (imgUrl != null && imgUrl.contains("/uploads/")) {
            String fileName = imgUrl.substring(imgUrl.lastIndexOf("/") + 1);
            if (!fileName.startsWith("auto-")) {
                Path uploadPath = Paths.get("uploads").toAbsolutePath().normalize();
                Path filePath = uploadPath.resolve(fileName);
                try {
                    Files.deleteIfExists(filePath);
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }
        categoryRepository.delete(existingCategory);
    }

    private CategoryResponse convertToResponse(CategoryEntity newCategory) {
       Integer itemsCount= itemRepository.countByCategoryId(newCategory.getId());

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
