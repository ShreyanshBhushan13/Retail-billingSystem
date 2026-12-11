package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.entity.PurchaseOrderEntity;
import in.hisabkitab.billingsoftware.io.PurchaseOrderRequest;
import in.hisabkitab.billingsoftware.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/purchase-orders")
public class PurchaseOrderController {
    private final PurchaseOrderService purchaseOrderService;

    @GetMapping
    public List<PurchaseOrderEntity> list() { return purchaseOrderService.list(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderEntity create(@RequestBody PurchaseOrderRequest request) {
        return purchaseOrderService.createDraft(request);
    }

    @PostMapping("/{orderNumber}/receive")
    public PurchaseOrderEntity receive(@PathVariable String orderNumber) {
        return purchaseOrderService.receive(orderNumber);
    }

    @PostMapping("/{orderNumber}/cancel")
    public PurchaseOrderEntity cancel(@PathVariable String orderNumber) {
        return purchaseOrderService.cancel(orderNumber);
    }
}
