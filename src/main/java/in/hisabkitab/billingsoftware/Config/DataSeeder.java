package in.hisabkitab.billingsoftware.Config;

import in.hisabkitab.billingsoftware.entity.*;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.io.PaymentMethod;
import in.hisabkitab.billingsoftware.repository.*;
import in.hisabkitab.billingsoftware.service.ImageResolverService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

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
    private final Environment environment;
    @Override
    public void run(String... args) {
        seedUsers();
        backfillMissingImages();
        seedPromos();
        boolean demoDataProfileActive = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> "dev".equalsIgnoreCase(profile));
        if (demoDataProfileActive) {
            seedSampleOrders();
        }
    }

    private void backfillMissingImages() {
        for (CategoryEntity c : categoryRepository.findAll()) {
            if (c.getImgUrl() != null && c.getImgUrl().contains("/auto-")) {
                c.setImgUrl("");
                categoryRepository.save(c);
            }
        }
        for (ItemEntity item : itemRepository.findAll()) {
            if (item.getImgUrl() == null || item.getImgUrl().isBlank() || item.getImgUrl().contains("/auto-")) {
                String catName = item.getCategory() != null ? item.getCategory().getName() : "";
                StoreContext.setStoreId(item.getStoreId());
                try {
                    item.setImgUrl(imageResolverService.resolveItemImageUrl(item.getName(), catName));
                    itemRepository.save(item);
                } catch (RuntimeException ex) {
                    log.warn("Could not create an AI photo for legacy catalog item ID {}; image backfill will retry on item edit.", item.getItemId());
                } finally {
                    StoreContext.clear();
                }
            }
        }
    }

    private void seedUsers() {
        disableLegacyDemoAccount("admin@store.com");
        disableLegacyDemoAccount("cashier@store.com");
        log.info("Legacy demo accounts are disabled; create the first administrator with Google sign-up.");
    }

    private void disableLegacyDemoAccount(String email) {
        userRepository.findByEmail(email).ifPresent(user -> {
            user.setAccessApproved(false);
            userRepository.save(user);
        });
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
