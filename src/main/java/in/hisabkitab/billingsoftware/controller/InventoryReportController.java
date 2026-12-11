package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.io.InventoryReportResponse;
import in.hisabkitab.billingsoftware.service.InventoryReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/inventory/reports")
public class InventoryReportController {
    private final InventoryReportService inventoryReportService;
    @GetMapping public InventoryReportResponse report(@RequestParam(defaultValue = "90") int days) {
        return inventoryReportService.report(days);
    }
}
