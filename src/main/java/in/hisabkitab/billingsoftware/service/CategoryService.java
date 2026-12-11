package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.io.CategoryRequest;
import in.hisabkitab.billingsoftware.io.CategoryResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface CategoryService {

    CategoryResponse add(CategoryRequest request, MultipartFile file);
    CategoryResponse update(String categoryId, CategoryRequest request, MultipartFile file);
    List<CategoryResponse> read();
    List<CategoryResponse> readArchived();

    void delete(String categoryId);
    void permanentlyDeleteArchived(String categoryId);
    void restore(String categoryId);
    int generateMissingImages();

}
