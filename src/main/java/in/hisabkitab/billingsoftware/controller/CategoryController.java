package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.io.CategoryRequest;
import in.hisabkitab.billingsoftware.io.CategoryResponse;
import in.hisabkitab.billingsoftware.service.CategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;



import java.util.List;

@RestController
//@RequestMapping("/categories")
@RequiredArgsConstructor
public class CategoryController {
    private final CategoryService categoryService;


    @PostMapping("/admin/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse addCategory(@RequestPart("category") String categoryString,
                                        @RequestPart(value = "file", required = false) MultipartFile file) {
        return categoryService.add(parseCategoryRequest(categoryString), file);
    }

    @PutMapping("/admin/categories/{categoryId}")
    public CategoryResponse updateCategory(@PathVariable String categoryId,
                                           @RequestPart("category") String categoryString,
                                           @RequestPart(value = "file", required = false) MultipartFile file) {
        return categoryService.update(categoryId, parseCategoryRequest(categoryString), file);
    }

    private CategoryRequest parseCategoryRequest(String categoryString) {
        ObjectMapper objectMapper = new ObjectMapper();
        try {
            return objectMapper.readValue(categoryString, CategoryRequest.class);
        } catch (JsonProcessingException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Exception occurred while parsing JSON: " + ex.getMessage());
        }
    }

    @GetMapping("/categories")
    public List<CategoryResponse> fetchCategories() {
        return categoryService.read();
    }

    @GetMapping("/admin/categories/archived")
    public List<CategoryResponse> fetchArchivedCategories() {
        return categoryService.readArchived();
    }

    @PostMapping("/admin/categories/{categoryId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(@PathVariable String categoryId) {
        categoryService.restore(categoryId);
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/admin/categories/{categoryId}")
    public void remove(@PathVariable String categoryId) {
        categoryService.delete(categoryId);
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/admin/categories/{categoryId}/permanent")
    public void permanentlyDelete(@PathVariable String categoryId) {
        categoryService.permanentlyDeleteArchived(categoryId);
    }

    @PostMapping("/admin/categories/generate-missing-images")
    public java.util.Map<String, Integer> generateMissingImages() {
        return java.util.Map.of("updatedCount", categoryService.generateMissingImages());
    }
}
