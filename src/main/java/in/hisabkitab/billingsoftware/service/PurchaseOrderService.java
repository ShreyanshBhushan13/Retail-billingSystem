package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.PurchaseOrderEntity;
import in.hisabkitab.billingsoftware.entity.PurchaseOrderLineEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.PurchaseOrderRequest;
import in.hisabkitab.billingsoftware.io.StockReceiptLine;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.PurchaseOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PurchaseOrderService {
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ItemRepository itemRepository;
    private final ItemService itemService;
    private final AuditLogService auditLogService;

    public List<PurchaseOrderEntity> list() {
        return purchaseOrderRepository.findAllByStoreIdOrderByCreatedAtDesc(StoreContext.getStoreId());
    }

    @Transactional
    public PurchaseOrderEntity createDraft(PurchaseOrderRequest request) {
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new BusinessException("Add at least one product to the purchase order");
        }
        String storeId = StoreContext.getStoreId();
        PurchaseOrderEntity order = PurchaseOrderEntity.builder()
                .storeId(storeId)
                .orderNumber("PO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .supplierName(request.getSupplierName() == null ? "" : request.getSupplierName().trim())
                .status("DRAFT")
                .estimatedTotal(BigDecimal.ZERO.setScale(2))
                .lines(new ArrayList<>())
                .build();

        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseOrderRequest.Line requested : request.getLines()) {
            if (requested.getQuantity() == null || requested.getQuantity() <= 0) {
                throw new BusinessException("Every purchase order quantity must be greater than zero");
            }
            ItemEntity item = itemRepository.findByItemIdAndStoreId(requested.getItemId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found: " + requested.getItemId()));
            if (Boolean.TRUE.equals(item.getArchived())) throw new BusinessException("Restore archived products before ordering them");
            BigDecimal unitCost = requested.getUnitCost() != null ? requested.getUnitCost() : item.getPurchaseCost();
            if (unitCost != null && unitCost.signum() < 0) throw new BusinessException("Unit costs cannot be negative");
            BigDecimal lineTotal = unitCost == null ? null : unitCost.multiply(BigDecimal.valueOf(requested.getQuantity())).setScale(2, RoundingMode.HALF_UP);
            if (lineTotal != null) total = total.add(lineTotal);
            order.getLines().add(PurchaseOrderLineEntity.builder()
                    .itemId(item.getItemId()).itemName(item.getName()).sku(item.getSku())
                    .quantity(requested.getQuantity()).unitCost(unitCost).lineTotal(lineTotal).build());
        }
        order.setEstimatedTotal(total.setScale(2, RoundingMode.HALF_UP));
        order = purchaseOrderRepository.save(order);
        auditLogService.log("CREATE_PURCHASE_ORDER", "PURCHASE_ORDER", order.getOrderNumber(),
                "Saved reviewed purchase order draft with " + order.getLines().size() + " line(s)");
        return order;
    }

    @Transactional
    public PurchaseOrderEntity receive(String orderNumber) {
        PurchaseOrderEntity order = purchaseOrderRepository.findByOrderNumberAndStoreId(orderNumber, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found: " + orderNumber));
        if (!"DRAFT".equals(order.getStatus())) throw new BusinessException("Only draft purchase orders can be received");
        List<StockReceiptLine> receiptLines = order.getLines().stream().map(line -> {
            StockReceiptLine receipt = new StockReceiptLine();
            receipt.setItemId(line.getItemId());
            receipt.setQuantity(line.getQuantity());
            receipt.setUnitCost(line.getUnitCost());
            return receipt;
        }).toList();
        itemService.receiveStock(receiptLines, "PURCHASE_ORDER_RECEIPT", orderNumber);
        order.setStatus("RECEIVED");
        order = purchaseOrderRepository.save(order);
        auditLogService.log("RECEIVE_PURCHASE_ORDER", "PURCHASE_ORDER", orderNumber,
                "Received purchase order and updated product stock");
        return order;
    }

    @Transactional
    public PurchaseOrderEntity cancel(String orderNumber) {
        PurchaseOrderEntity order = purchaseOrderRepository.findByOrderNumberAndStoreId(orderNumber, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found: " + orderNumber));
        if (!"DRAFT".equals(order.getStatus())) throw new BusinessException("Only draft purchase orders can be cancelled");
        order.setStatus("CANCELLED");
        return purchaseOrderRepository.save(order);
    }
}
