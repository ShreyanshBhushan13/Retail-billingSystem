package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.io.CustomerResponse;
import in.hisabkitab.billingsoftware.service.CustomerSegmentationService;
import in.hisabkitab.billingsoftware.service.CustomerService;
import in.hisabkitab.billingsoftware.service.OrderService;
import in.hisabkitab.billingsoftware.util.IndianMobileNumber;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/customers")
@RequiredArgsConstructor
public class CustomerController {
    private final CustomerService customerService;
    private final OrderService orderService;
    private final CustomerSegmentationService customerSegmentationService;

    @GetMapping("/lookup")
    public ResponseEntity<CustomerResponse> lookupByPhone(@RequestParam String phone) {
        return customerService.lookupByPhone(phone)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    @GetMapping("/top")
    public List<CustomerResponse> getTopCustomers() {
        return customerService.getTopCustomers();
    }

    @GetMapping("/segments")
    public Map<String, Object> getCustomerSegments() {
        return customerSegmentationService.segmentStoreCustomers();
    }

    @GetMapping("/{phone}/orders")
    public Map<String, Object> getCustomerLedger(@PathVariable String phone) {
        String cleanPhone = IndianMobileNumber.requireValid(phone == null ? null : phone.trim());
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("customer", customerService.lookupByPhone(cleanPhone).orElse(null));
        response.put("orders", orderService.findOrdersByPhone(cleanPhone));
        return response;
    }

    @GetMapping("/segment-orders")
    public Map<String, Object> getSegmentCustomerOrders(
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String name) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("orders", orderService.findOrdersByCustomer(phone, name));
        return response;
    }
}
