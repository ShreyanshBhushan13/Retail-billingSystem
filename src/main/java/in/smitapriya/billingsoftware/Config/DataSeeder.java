package in.smitapriya.billingsoftware.Config;

import in.smitapriya.billingsoftware.entity.*;
import in.smitapriya.billingsoftware.io.PaymentDetails;
import in.smitapriya.billingsoftware.io.PaymentMethod;
import in.smitapriya.billingsoftware.repository.*;
import in.smitapriya.billingsoftware.service.ImageResolverService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.Arrays;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final ItemRepository itemRepository;
    private final PromoCodeRepository promoCodeRepository;
    private final OrderEntityRepository orderEntityRepository;
    private final CustomerRepository customerRepository;
    private final ImageResolverService imageResolverService;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    @Override
    public void run(String... args) {
        seedUsers();
        seedCatalog();
        backfillMissingImages();
        seedPromos();
        seedSampleOrders();
    }

    private void backfillMissingImages() {
        for (CategoryEntity c : categoryRepository.findAll()) {
            if (c.getImgUrl() == null || c.getImgUrl().isBlank() || c.getImgUrl().contains("/auto-")) {
                c.setImgUrl(imageResolverService.resolveCategoryImageUrl(c.getName(), c.getBgColor()));
                categoryRepository.save(c);
            }
        }
        for (ItemEntity item : itemRepository.findAll()) {
            if (item.getImgUrl() == null || item.getImgUrl().isBlank() || item.getImgUrl().contains("/auto-")) {
                String catName = item.getCategory() != null ? item.getCategory().getName() : "";
                String catImg = item.getCategory() != null ? item.getCategory().getImgUrl() : "";
                item.setImgUrl(imageResolverService.resolveItemImageUrl(item.getName(), catName, catImg));
                itemRepository.save(item);
            }
        }
    }

    private void seedUsers() {
        if (userRepository.count() == 0) {
            userRepository.saveAll(List.of(
                    UserEntity.builder()
                            .userId(UUID.randomUUID().toString())
                            .name("Store Admin")
                            .email("admin@store.com")
                            .password(passwordEncoder.encode("admin123"))
                            .role("ROLE_ADMIN")
                            .build(),
                    UserEntity.builder()
                            .userId(UUID.randomUUID().toString())
                            .name("Counter Cashier")
                            .email("cashier@store.com")
                            .password(passwordEncoder.encode("cashier123"))
                            .role("ROLE_USER")
                            .build()
            ));
            log.info("Seeded default users: admin@store.com / admin123 and cashier@store.com / cashier123");
            return;
        }

        boolean devProfileActive = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> "dev".equalsIgnoreCase(profile));
        if (devProfileActive) {
            seedDemoUserIfMissing("admin@store.com", "Store Admin", "admin123", "ROLE_ADMIN");
            seedDemoUserIfMissing("cashier@store.com", "Counter Cashier", "cashier123", "ROLE_USER");
        }
    }

    private void seedDemoUserIfMissing(String email, String name, String rawPassword, String role) {
        if (userRepository.findByEmail(email).isPresent()) {
            return;
        }
        userRepository.save(UserEntity.builder()
                .userId(UUID.randomUUID().toString())
                .name(name)
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .role(role)
                .build());
        log.info("Seeded missing development demo account {}", email);
    }

    private void seedCatalog() {
        if (categoryRepository.count() > 0) {
            return;
        }
        CategoryEntity beverages = categoryRepository.save(CategoryEntity.builder()
                .categoryId(UUID.randomUUID().toString())
                .name("Beverages")
                .description("Coffee, tea, and cold drinks")
                .bgColor("#0d6efd")
                .imgUrl("")
                .build());

        CategoryEntity snacks = categoryRepository.save(CategoryEntity.builder()
                .categoryId(UUID.randomUUID().toString())
                .name("Snacks")
                .description("Biscuits, chocolates, and chips")
                .bgColor("#198754")
                .imgUrl("")
                .build());

        CategoryEntity groceries = categoryRepository.save(CategoryEntity.builder()
                .categoryId(UUID.randomUUID().toString())
                .name("Groceries")
                .description("Everyday staples and dairy")
                .bgColor("#fd7e14")
                .imgUrl("")
                .build());

        itemRepository.saveAll(List.of(
                ItemEntity.builder()
                        .itemId(UUID.randomUUID().toString())
                        .name("Masala Chai 250g")
                        .description("Assam spiced loose leaf tea")
                        .price(new BigDecimal("149.00"))
                        .sku("SKU-CHAI250")
                        .stockQuantity(35)
                        .lowStockThreshold(8)
                        .gstRate(5.0)
                        .category(beverages)
                        .imgUrl("")
                        .build(),
                ItemEntity.builder()
                        .itemId(UUID.randomUUID().toString())
                        .name("Arabica Roast Coffee 200g")
                        .description("Medium roast filter coffee pack")
                        .price(new BigDecimal("299.00"))
                        .sku("SKU-COF200")
                        .stockQuantity(4)
                        .lowStockThreshold(5)
                        .gstRate(5.0)
                        .category(beverages)
                        .imgUrl("")
                        .build(),
                ItemEntity.builder()
                        .itemId(UUID.randomUUID().toString())
                        .name("Dark Chocolate 70%")
                        .description("Rich 100g dark chocolate bar")
                        .price(new BigDecimal("120.00"))
                        .sku("SKU-CHOC70")
                        .stockQuantity(25)
                        .lowStockThreshold(5)
                        .gstRate(18.0)
                        .category(snacks)
                        .imgUrl("")
                        .build(),
                ItemEntity.builder()
                        .itemId(UUID.randomUUID().toString())
                        .name("Salted Kettle Chips")
                        .description("Crispy sea-salt potato chips")
                        .price(new BigDecimal("60.00"))
                        .sku("SKU-CHIP01")
                        .stockQuantity(40)
                        .lowStockThreshold(10)
                        .gstRate(12.0)
                        .category(snacks)
                        .imgUrl("")
                        .build(),
                ItemEntity.builder()
                        .itemId(UUID.randomUUID().toString())
                        .name("Organic Honey 500g")
                        .description("Pure wild forest honey jar")
                        .price(new BigDecimal("350.00"))
                        .sku("SKU-HNY500")
                        .stockQuantity(3)
                        .lowStockThreshold(5)
                        .gstRate(5.0)
                        .category(groceries)
                        .imgUrl("")
                        .build()
        ));
        log.info("Seeded sample retail categories and items");
    }

    private void seedPromos() {
        if (promoCodeRepository.count() > 0) {
            return;
        }
        promoCodeRepository.save(PromoCodeEntity.builder()
                .code("SAVE10")
                .discountType(PromoCodeEntity.DiscountType.PERCENTAGE)
                .discountValue(10.0)
                .minOrderAmount(100.0)
                .maxDiscountAmount(200.0)
                .expiryDate(LocalDate.now().plusYears(1))
                .active(true)
                .build());
    }

    private void seedSampleOrders() {
        if (orderEntityRepository.count() > 0) {
            return;
        }
        List<ItemEntity> items = itemRepository.findAll();
        if (items.isEmpty()) {
            return;
        }
        ItemEntity first = items.get(0);
        ItemEntity second = items.size() > 1 ? items.get(1) : first;

        LocalDateTime now = LocalDateTime.now();

        OrderEntity o1 = OrderEntity.builder()
                .orderId("ORD-DEMO-1001")
                .customerName("Aarav Sharma")
                .phoneNumber("9876543210")
                .subtotal(first.getPrice().doubleValue() * 2)
                .discountAmount(0.0)
                .tax(Math.round(first.getPrice().doubleValue() * 2 * 0.05 * 100.0) / 100.0)
                .grandTotal(Math.round(first.getPrice().doubleValue() * 2 * 1.05 * 100.0) / 100.0)
                .loyaltyPointsEarned(2)
                .loyaltyPointsRedeemed(0)
                .cashierEmail("admin@store.com")
                .paymentMethod(PaymentMethod.CASH)
                .stockDeducted(false)
                .stockRestored(false)
                .createdAt(now.minusHours(2))
                .paymentDetails(PaymentDetails.builder()
                        .status(PaymentDetails.PaymentStatus.COMPLETED)
                        .cashAmount(Math.round(first.getPrice().doubleValue() * 2 * 1.05 * 100.0) / 100.0)
                        .upiAmount(0.0)
                        .cashTendered(500.0)
                        .changeReturned(Math.max(0.0, 500.0 - Math.round(first.getPrice().doubleValue() * 2 * 1.05 * 100.0) / 100.0))
                        .build())
                .items(List.of(OrderItemEntity.builder()
                        .itemId(first.getItemId())
                        .name(first.getName())
                        .price(first.getPrice().doubleValue())
                        .quantity(2)
                        .gstRate(first.getGstRate())
                        .taxAmount(Math.round(first.getPrice().doubleValue() * 2 * 0.05 * 100.0) / 100.0)
                        .build()))
                .build();

        OrderEntity o2 = OrderEntity.builder()
                .orderId("ORD-DEMO-1002")
                .customerName("Meera Nair")
                .phoneNumber("9123456780")
                .subtotal(second.getPrice().doubleValue() * 3)
                .discountAmount(0.0)
                .tax(Math.round(second.getPrice().doubleValue() * 3 * 0.05 * 100.0) / 100.0)
                .grandTotal(Math.round(second.getPrice().doubleValue() * 3 * 1.05 * 100.0) / 100.0)
                .loyaltyPointsEarned(3)
                .loyaltyPointsRedeemed(0)
                .cashierEmail("cashier@store.com")
                .paymentMethod(PaymentMethod.UPI)
                .stockDeducted(false)
                .stockRestored(false)
                .createdAt(now.minusDays(1))
                .paymentDetails(PaymentDetails.builder()
                        .status(PaymentDetails.PaymentStatus.COMPLETED)
                        .razorpayOrderId("order_demo_1002")
                        .razorpayPaymentId("pay_demo_1002")
                        .upiAmount(Math.round(second.getPrice().doubleValue() * 3 * 1.05 * 100.0) / 100.0)
                        .cashAmount(0.0)
                        .build())
                .items(List.of(OrderItemEntity.builder()
                        .itemId(second.getItemId())
                        .name(second.getName())
                        .price(second.getPrice().doubleValue())
                        .quantity(3)
                        .gstRate(second.getGstRate())
                        .taxAmount(Math.round(second.getPrice().doubleValue() * 3 * 0.05 * 100.0) / 100.0)
                        .build()))
                .build();

        OrderEntity o3 = OrderEntity.builder()
                .orderId("ORD-DEMO-1003")
                .customerName("Vikram Patel")
                .phoneNumber("9988776655")
                .subtotal(400.0)
                .discountAmount(40.0)
                .promoCode("SAVE10")
                .tax(18.0)
                .grandTotal(378.0)
                .loyaltyPointsEarned(3)
                .loyaltyPointsRedeemed(0)
                .cashierEmail("admin@store.com")
                .paymentMethod(PaymentMethod.SPLIT)
                .stockDeducted(false)
                .stockRestored(false)
                .createdAt(now.minusDays(2))
                .paymentDetails(PaymentDetails.builder()
                        .status(PaymentDetails.PaymentStatus.COMPLETED)
                        .cashAmount(178.0)
                        .upiAmount(200.0)
                        .razorpayOrderId("order_demo_1003")
                        .razorpayPaymentId("pay_demo_1003")
                        .build())
                .items(List.of(OrderItemEntity.builder()
                        .itemId(first.getItemId())
                        .name(first.getName())
                        .price(first.getPrice().doubleValue())
                        .quantity(2)
                        .gstRate(first.getGstRate())
                        .taxAmount(18.0)
                        .build()))
                .build();

        orderEntityRepository.saveAll(List.of(o1, o2, o3));

        if (customerRepository.count() == 0) {
            customerRepository.saveAll(List.of(
                    CustomerEntity.builder()
                            .customerId(UUID.randomUUID().toString())
                            .name("Aarav Sharma")
                            .phoneNumber("9876543210")
                            .loyaltyPoints(25)
                            .totalSpent(1250.0)
                            .visitCount(4)
                            .build(),
                    CustomerEntity.builder()
                            .customerId(UUID.randomUUID().toString())
                            .name("Meera Nair")
                            .phoneNumber("9123456780")
                            .loyaltyPoints(40)
                            .totalSpent(2100.0)
                            .visitCount(6)
                            .build()
            ));
        }
    }
}
