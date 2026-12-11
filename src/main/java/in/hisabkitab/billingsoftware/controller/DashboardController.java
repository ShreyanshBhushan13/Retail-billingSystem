package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.io.DashboardResponse;
import in.hisabkitab.billingsoftware.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final OrderService orderService;

    @GetMapping
    public DashboardResponse getDashboardData(@RequestParam(required = false) Integer year) {
        return orderService.getDashboardAnalytics(year);
    }
}
