package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.entity.InventoryLotEntity;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemLotAllocationEntity;
import in.hisabkitab.billingsoftware.exception.InsufficientStockException;
import in.hisabkitab.billingsoftware.repository.InventoryLotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class InventoryLotService {
    private final InventoryLotRepository lotRepository;
    private final StockMovementService stockMovementService;

    @Transactional
    public void receive(ItemEntity item, String batchNumber, LocalDate expiryDate, int quantity,
                        BigDecimal unitCost, String reference, String movementType) {
        if (quantity <= 0) return;
        String storeId = item.getStoreId();
        InventoryLotEntity lot = lotRepository.save(InventoryLotEntity.builder()
                .storeId(storeId)
                .itemId(item.getItemId())
                .batchNumber(clean(batchNumber))
                .expiryDate(expiryDate)
                .quantity(quantity)
                .unitCost(unitCost)
                .reference(reference)
                .build());
        int after = item.getStockQuantity() != null ? item.getStockQuantity() : quantity;
        stockMovementService.recordForStoreAndLot(storeId, item.getItemId(), item.getName(), movementType,
                quantity, after - quantity, after, reference, lot.getId(), lot.getBatchNumber());
    }

    @Transactional
    public List<OrderItemLotAllocationEntity> allocateFefo(String storeId, ItemEntity item, int quantity,
                                                            int aggregateStockBefore, String reference) {
        return allocateFefo(storeId, item, quantity, aggregateStockBefore, reference, "SALE");
    }

    @Transactional
    public List<OrderItemLotAllocationEntity> allocateFefo(String storeId, ItemEntity item, int quantity,
                                                            int aggregateStockBefore, String reference,
                                                            String movementType) {
        List<InventoryLotEntity> lots = lotRepository.findAvailableForUpdate(storeId, item.getItemId(), LocalDate.now());
        // Older/imported rows may predate lot tracking. Convert their aggregate balance once,
        // while the caller holds the item row lock, then apply normal FEFO allocation.
        if (lots.isEmpty() && !lotRepository.existsByStoreIdAndItemId(storeId, item.getItemId())
                && aggregateStockBefore > 0) {
            InventoryLotEntity legacyLot = lotRepository.save(InventoryLotEntity.builder()
                    .storeId(storeId)
                    .itemId(item.getItemId())
                    .batchNumber(item.getBatchNumber())
                    .expiryDate(item.getExpiryDate())
                    .quantity(aggregateStockBefore)
                    .unitCost(item.getPurchaseCost())
                    .reference("legacy-stock-backfill")
                    .build());
            lots = List.of(legacyLot);
        }
        int available = lots.stream().mapToInt(lot -> lot.getQuantity() == null ? 0 : lot.getQuantity()).sum();
        if (available < quantity) {
            throw new InsufficientStockException("Insufficient unexpired stock for '" + item.getName()
                    + "'. Available: " + available + " " + (item.getBaseUnit() == null ? "pcs" : item.getBaseUnit()));
        }

        int remaining = quantity;
        int aggregateAfter = aggregateStockBefore;
        List<OrderItemLotAllocationEntity> allocations = new ArrayList<>();
        for (InventoryLotEntity lot : lots) {
            if (remaining == 0) break;
            int beforeLot = lot.getQuantity();
            int taken = Math.min(beforeLot, remaining);
            lot.setQuantity(beforeLot - taken);
            lotRepository.save(lot);
            allocations.add(OrderItemLotAllocationEntity.builder().inventoryLotId(lot.getId()).quantity(taken).build());
            stockMovementService.recordForStoreAndLot(storeId, item.getItemId(), item.getName(), movementType,
                    -taken, aggregateAfter, aggregateAfter - taken, reference, lot.getId(), lot.getBatchNumber());
            aggregateAfter -= taken;
            remaining -= taken;
        }
        return allocations;
    }

    @Transactional
    public int restoreAllocations(String storeId, ItemEntity item, List<OrderItemLotAllocationEntity> allocations,
                                  int aggregateStockBefore, String reference, String movementType) {
        int aggregate = aggregateStockBefore;
        for (OrderItemLotAllocationEntity allocation : allocations) {
            if (allocation.getQuantity() == null || allocation.getQuantity() <= 0) continue;
            InventoryLotEntity lot = lotRepository.findById(allocation.getInventoryLotId())
                    .filter(candidate -> candidate.getStoreId().equals(storeId)
                            && candidate.getItemId().equals(item.getItemId()))
                    .orElseThrow(() -> new IllegalStateException("A sold inventory lot could not be found for item " + item.getItemId()));
            int quantity = allocation.getQuantity();
            lot.setQuantity(Math.addExact(lot.getQuantity() == null ? 0 : lot.getQuantity(), quantity));
            lotRepository.save(lot);
            stockMovementService.recordForStoreAndLot(storeId, item.getItemId(), item.getName(), movementType,
                    quantity, aggregate, aggregate + quantity, reference, lot.getId(), lot.getBatchNumber());
            aggregate += quantity;
        }
        return aggregate - aggregateStockBefore;
    }

    public List<InventoryLotEntity> listLots(String storeId, String itemId) {
        return lotRepository.findByStoreIdAndItemIdOrderByExpiryDateAsc(storeId, itemId);
    }

    @Transactional
    public void reconcileAggregateStock(ItemEntity item, int targetQuantity, String reference) {
        int current = item.getStockQuantity() == null ? 0 : item.getStockQuantity();
        int delta = targetQuantity - current;
        if (delta > 0) {
            item.setStockQuantity(targetQuantity);
            receive(item, null, null, delta, item.getPurchaseCost(), reference, "ADJUSTMENT");
            return;
        }
        if (delta == 0) return;
        int remaining = Math.abs(delta);
        int aggregate = current;
        for (InventoryLotEntity lot : lotRepository.findAllAvailableForUpdate(item.getStoreId(), item.getItemId())) {
            if (remaining == 0) break;
            int before = lot.getQuantity();
            int removed = Math.min(before, remaining);
            lot.setQuantity(before - removed);
            lotRepository.save(lot);
            stockMovementService.recordForStoreAndLot(item.getStoreId(), item.getItemId(), item.getName(),
                    "ADJUSTMENT", -removed, aggregate, aggregate - removed, reference, lot.getId(), lot.getBatchNumber());
            aggregate -= removed;
            remaining -= removed;
        }
        if (remaining > 0) {
            throw new IllegalStateException("Inventory lot quantities are lower than the product stock balance");
        }
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
