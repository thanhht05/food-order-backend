package com.thanh.foodorder.feature.ai.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.thanh.foodorder.feature.ai.dto.ProductToolItem;
import com.thanh.foodorder.feature.category.domain.Category;
import com.thanh.foodorder.feature.category.repository.CategoryRepository;
import com.thanh.foodorder.feature.product.domain.Product;
import com.thanh.foodorder.feature.product.enums.ProductStatus;
import com.thanh.foodorder.feature.product.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
class FoodOrderToolsTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    private FoodOrderTools foodOrderTools;

    @BeforeEach
    void setUp() {
        foodOrderTools = new FoodOrderTools(productRepository, categoryRepository);
    }

    @Test
    void getCategories_returnsSortedNames() {
        Category drink = new Category();
        drink.setName("Đồ uống");
        Category chicken = new Category();
        chicken.setName("Gà rán");

        when(categoryRepository.findAll(Sort.by(Sort.Direction.ASC, "name")))
                .thenReturn(List.of(chicken, drink));

        List<String> result = foodOrderTools.getCategories();

        assertThat(result).containsExactly("Gà rán", "Đồ uống");
    }

    @Test
    void searchProducts_normalizesInputsAndMapsToolItems() {
        Category category = new Category();
        category.setName("Gà rán");

        Product product = Product.builder()
                .id(10L)
                .name("Gà rán cay")
                .price(new BigDecimal("65000"))
                .sold(120)
                .quantity(20)
                .status(ProductStatus.ACTIVE)
                .description("Giòn cay đậm vị")
                .category(category)
                .build();

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        when(productRepository.searchActiveProductsForAi(
                eq("cay"),
                isNull(),
                eq(new BigDecimal("50000")),
                eq(new BigDecimal("100000")),
                eq(ProductStatus.ACTIVE),
                pageableCaptor.capture()))
                .thenReturn(List.of(product));

        List<ProductToolItem> result = foodOrderTools.searchProducts(
                "  cay  ",
                "   ",
                new BigDecimal("50000"),
                new BigDecimal("100000"),
                "sold_desc");

        assertThat(result).hasSize(1);
        assertThat(result.get(0)).isEqualTo(new ProductToolItem(
                10L,
                "Gà rán cay",
                new BigDecimal("65000"),
                "Gà rán",
                120,
                "Giòn cay đậm vị"));

        Pageable usedPageable = pageableCaptor.getValue();
        assertThat(usedPageable.getPageSize()).isEqualTo(10);
        assertThat(usedPageable.getSort().getOrderFor("sold").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void getBestSellers_clampsLimitAndDefaultsWhenNull() {
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        when(productRepository.findTopBestSellersForAi(
                eq("Gà rán"),
                eq(ProductStatus.ACTIVE),
                pageableCaptor.capture()))
                .thenReturn(List.of());

        foodOrderTools.getBestSellers(" Gà rán ", 99);
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(10);

        foodOrderTools.getBestSellers("Gà rán", null);
        verify(productRepository).findTopBestSellersForAi(
                eq("Gà rán"),
                eq(ProductStatus.ACTIVE),
                eq(org.springframework.data.domain.PageRequest.of(0, 5)));
    }
}
