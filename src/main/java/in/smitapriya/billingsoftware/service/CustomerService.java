package in.smitapriya.billingsoftware.service;

import in.smitapriya.billingsoftware.entity.CustomerEntity;
import in.smitapriya.billingsoftware.exception.BusinessException;
import in.smitapriya.billingsoftware.io.CustomerResponse;
import in.smitapriya.billingsoftware.repository.CustomerRepository;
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
        return customerRepository.findByPhoneNumber(phone.trim()).map(this::toResponse);
    }

    public List<CustomerResponse> getTopCustomers() {
        return customerRepository.findTop20ByOrderByTotalSpentDesc()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CustomerEntity upsertAndApplyLoyalty(String name, String phoneNumber,
                                                int requestedRedeemPoints,
                                                double finalGrandTotal) {
        String cleanPhone = phoneNumber.trim();
        CustomerEntity customer = customerRepository.findByPhoneNumber(cleanPhone)
                .orElseGet(() -> CustomerEntity.builder()
                        .customerId(UUID.randomUUID().toString())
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

        // Earn 1 loyalty point per ₹100 spent
        int earned = (int) Math.floor(Math.max(0.0, finalGrandTotal) / 100.0);
        customer.setLoyaltyPoints(currentPoints + earned);
        customer.setTotalSpent((customer.getTotalSpent() != null ? customer.getTotalSpent() : 0.0) + finalGrandTotal);
        customer.setVisitCount((customer.getVisitCount() != null ? customer.getVisitCount() : 0) + 1);

        return customerRepository.save(customer);
    }

    @Transactional
    public void revertLoyaltyForOrder(String phoneNumber, int redeemed, int earned, double orderTotal) {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            return;
        }
        customerRepository.findByPhoneNumber(phoneNumber.trim()).ifPresent(c -> {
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
