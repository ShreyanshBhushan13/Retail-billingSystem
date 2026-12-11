package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.CustomerEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.CustomerResponse;
import in.hisabkitab.billingsoftware.repository.CustomerRepository;
import in.hisabkitab.billingsoftware.util.IndianMobileNumber;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository customerRepository;

    public Optional<CustomerResponse> lookupByPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return Optional.empty();
        }
        return customerRepository.findByStoreIdAndPhoneNumber(
                StoreContext.getStoreId(),
                IndianMobileNumber.requireValid(phone.trim()))
                .map(this::toResponse);
    }

    public List<CustomerResponse> getTopCustomers() {
        return customerRepository.findTop20ByStoreIdOrderByTotalSpentDesc(StoreContext.getStoreId())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CustomerEntity upsertAndApplyLoyalty(String name, String phoneNumber,
                                                int requestedRedeemPoints,
                                                double finalGrandTotal) {
        return upsertAndApplyLoyaltyForStore(StoreContext.getStoreId(), name, phoneNumber,
                requestedRedeemPoints, finalGrandTotal);
    }

    @Transactional
    public CustomerEntity upsertAndApplyLoyaltyForStore(String storeId, String name, String phoneNumber,
                                                        int requestedRedeemPoints,
                                                        double finalGrandTotal) {
        int defaultEarned = (int) Math.floor(Math.max(0.0, finalGrandTotal) / 100.0);
        return upsertAndApplyLoyaltyForStore(storeId, name, phoneNumber, requestedRedeemPoints,
                defaultEarned, finalGrandTotal);
    }

    @Transactional
    public CustomerEntity upsertAndApplyLoyaltyForStore(String storeId, String name, String phoneNumber,
                                                        int requestedRedeemPoints,
                                                        int earnedPoints,
                                                        double finalGrandTotal) {
        String targetStore = (storeId == null || storeId.isBlank()) ? StoreContext.getStoreId() : storeId;
        String cleanPhone = IndianMobileNumber.requireValid(phoneNumber == null ? null : phoneNumber.trim());
        CustomerEntity customer = customerRepository.findByStoreIdAndPhoneNumber(targetStore, cleanPhone)
                .orElseGet(() -> CustomerEntity.builder()
                        .customerId(UUID.randomUUID().toString())
                        .storeId(targetStore)
                        .phoneNumber(cleanPhone)
                        .name(name)
                        .loyaltyPoints(0)
                        .totalSpent(0.0)
                        .visitCount(0)
                        .build());

        if (name != null && !name.isBlank()) {
            customer.setName(name.trim());
        }

        int currentPoints = customer.getLoyaltyPoints() != null ? customer.getLoyaltyPoints() : 0;
        if (requestedRedeemPoints > 0) {
            if (requestedRedeemPoints > currentPoints) {
                throw new BusinessException("Customer only has " + currentPoints + " loyalty points available");
            }
            currentPoints -= requestedRedeemPoints;
        }

        customer.setLoyaltyPoints(currentPoints + Math.max(0, earnedPoints));
        customer.setTotalSpent((customer.getTotalSpent() != null ? customer.getTotalSpent() : 0.0) + finalGrandTotal);
        customer.setVisitCount((customer.getVisitCount() != null ? customer.getVisitCount() : 0) + 1);

        return customerRepository.save(customer);
    }

    @Transactional
    public void revertLoyaltyForOrder(String phoneNumber, int redeemed, int earned, double orderTotal) {
        revertLoyaltyForOrderForStore(StoreContext.getStoreId(), phoneNumber, redeemed, earned, orderTotal);
    }

    @Transactional
    public void revertLoyaltyForOrderForStore(String storeId, String phoneNumber, int redeemed, int earned, double orderTotal) {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            return;
        }
        String targetStore = (storeId == null || storeId.isBlank()) ? StoreContext.getStoreId() : storeId;
        customerRepository.findByStoreIdAndPhoneNumber(targetStore, phoneNumber.trim()).ifPresent(c -> {
            int pts = (c.getLoyaltyPoints() != null ? c.getLoyaltyPoints() : 0) - earned + redeemed;
            c.setLoyaltyPoints(Math.max(0, pts));
            c.setTotalSpent(Math.max(0.0, (c.getTotalSpent() != null ? c.getTotalSpent() : 0.0) - orderTotal));
            c.setVisitCount(Math.max(0, (c.getVisitCount() != null ? c.getVisitCount() : 0) - 1));
            customerRepository.save(c);
        });
    }

    public CustomerResponse toResponse(CustomerEntity c) {
        return CustomerResponse.builder()
                .customerId(c.getCustomerId())
                .name(c.getName())
                .phoneNumber(c.getPhoneNumber())
                .email(c.getEmail())
                .loyaltyPoints(c.getLoyaltyPoints())
                .totalSpent(c.getTotalSpent())
                .visitCount(c.getVisitCount())
                .build();
    }
}
