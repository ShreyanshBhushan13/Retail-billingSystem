package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.entity.StockTransferEntity;
import in.hisabkitab.billingsoftware.io.StockTransferActionRequest;
import in.hisabkitab.billingsoftware.io.StockTransferRequest;
import in.hisabkitab.billingsoftware.io.StoreOptionResponse;
import in.hisabkitab.billingsoftware.service.StockTransferService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/stock-transfers")
public class StockTransferController {
    private final StockTransferService stockTransferService;

    @GetMapping("/stores")
    public List<StoreOptionResponse> stores() { return stockTransferService.storeOptions(); }

    @GetMapping
    public List<StockTransferEntity> list() { return stockTransferService.list(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StockTransferEntity request(@RequestBody StockTransferRequest request) {
        return stockTransferService.request(request);
    }

    @PostMapping("/{number}/approve")
    public StockTransferEntity approve(@PathVariable String number, @RequestBody StockTransferActionRequest request) {
        return stockTransferService.approve(number, request);
    }

    @PostMapping("/{number}/reject")
    public StockTransferEntity reject(@PathVariable String number, @RequestBody(required = false) Map<String, String> request) {
        return stockTransferService.reject(number, request == null ? null : request.get("notes"));
    }

    @PostMapping("/{number}/dispatch")
    public StockTransferEntity dispatch(@PathVariable String number) {
        return stockTransferService.dispatch(number);
    }

    @PostMapping("/{number}/receive")
    public StockTransferEntity receive(@PathVariable String number, @RequestBody StockTransferActionRequest request) {
        return stockTransferService.receive(number, request);
    }

    @PostMapping("/{number}/cancel")
    public StockTransferEntity cancel(@PathVariable String number) {
        return stockTransferService.cancel(number);
    }
}
