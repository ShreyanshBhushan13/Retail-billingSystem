package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.io.CustomerResponse;
import in.hisabkitab.billingsoftware.service.CustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/customers")
@RequiredArgsConstructor
public class CustomerController {
    private final CustomerService customerService;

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
}
