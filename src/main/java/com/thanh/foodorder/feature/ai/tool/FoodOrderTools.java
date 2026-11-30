package com.thanh.foodorder.feature.ai.tool;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import com.thanh.foodorder.feature.ai.dto.ProductToolItem;
import com.thanh.foodorder.feature.category.domain.Category;
import com.thanh.foodorder.feature.category.repository.CategoryRepository;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.product.enums.ProductStatus;
import com.thanh.foodorder.feature.product.repository.ProductRepository;

/**
 * Spring AI tools exposing catalog data for food recommendations.
 */
@Component
public class FoodOrderTools {

    private static final int MAX_SEARCH_RESULTS = 10;
    private static final int DEFAULT_BEST_SELLER_LIMIT = 5;

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    public FoodOrderTools(ProductRepository productRepository, CategoryRepository categoryRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
    }

    @Tool(description = "Get all available products category names in the store. Call this first when unsure about the exact category name.")
    public List<String> getCategories() {
        return categoryRepository.findAll(Sort.by(Sort.Direction.ASC, "name"))
                .stream()
                .map(Category::getName)
                .toList();
    }

    @Tool(description = "Search active, in-stock menu items by keyword, exact category name, minimum price (VND), maximum price (VND), and sort order.")
    public List<ProductToolItem> searchProducts(
            @ToolParam(required = false, description = "Keyword matching dish name or description, e.g. 'gà', 'cay', 'phô mai'") String keyword,
            @ToolParam(required = false, description = "Exact category name from getCategories") String category,
            @ToolParam(required = false, description = "Minimum price in VND, e.g. 50000 for 'trên 50k'") BigDecimal minPrice,
            @ToolParam(required = false, description = "Maximum price in VND, e.g. 100000 for 'dưới 100k'") BigDecimal maxPrice,
            @ToolParam(required = false, description = "Sort order: 'price_asc', 'price_desc', or 'sold_desc'. Defaults to 'price_asc'") String sortBy) {

        Sort sort = resolveSort(sortBy);
        List<Product> products = productRepository.searchActiveProductsForAi(
                normalize(keyword),
                normalize(category),
                minPrice,
                maxPrice,
                ProductStatus.ACTIVE,
                PageRequest.of(0, MAX_SEARCH_RESULTS, sort));

        return products.stream()
                .map(this::toToolItem)
                .toList();
    }

    @Tool(description = "Get top best-selling active, in-stock dishes, optionally filtered by exact category name. Useful for popular recommendations or fallback when search returns no results.")
    public List<ProductToolItem> getBestSellers(
            @ToolParam(required = false, description = "Optional exact category name from getCategories") String category,
            @ToolParam(required = false, description = "Number of dishes to return (1 to 10, defaults to 5)") Integer limit) {

        int resolvedLimit = (limit == null || limit < 1)
                ? DEFAULT_BEST_SELLER_LIMIT
                : Math.min(limit, MAX_SEARCH_RESULTS);

        List<Product> products = productRepository.findTopBestSellersForAi(
                normalize(category),
                ProductStatus.ACTIVE,
                PageRequest.of(0, resolvedLimit));

        return products.stream()
                .map(this::toToolItem)
                .toList();
    }

    private Sort resolveSort(String sortBy) {
        if (sortBy == null || sortBy.isBlank()) {
            return Sort.by(Sort.Direction.ASC, "price");
        }
        return switch (sortBy.trim().toLowerCase()) {
            case "price_desc" -> Sort.by(Sort.Direction.DESC, "price");
            case "sold_desc" -> Sort.by(Sort.Direction.DESC, "sold").and(Sort.by(Sort.Direction.ASC, "price"));
            default -> Sort.by(Sort.Direction.ASC, "price");
        };
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private ProductToolItem toToolItem(Product product) {
        String categoryName = product.getCategory() != null ? product.getCategory().getName() : null;
        return new ProductToolItem(
                product.getId(),
                product.getName(),
                product.getPrice(),
                categoryName,
                product.getSold(),
                product.getDescription());
    }
}
