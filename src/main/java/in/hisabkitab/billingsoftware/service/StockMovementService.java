package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.StockMovementEntity;
import in.hisabkitab.billingsoftware.repository.StockMovementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class StockMovementService {
    private final StockMovementRepository repository;

    public void record(String itemId, String itemName, String type, int delta,
                       int before, int after, String reference) {
        recordForStore(StoreContext.getStoreId(), itemId, itemName, type, delta, before, after, reference);
    }

    public void recordForStore(String storeId, String itemId, String itemName, String type, int delta,
                               int before, int after, String reference) {
        recordForStoreAndLot(storeId, itemId, itemName, type, delta, before, after, reference, null);
    }

    public void recordForStoreAndLot(String storeId, String itemId, String itemName, String type, int delta,
                                     int before, int after, String reference, Long inventoryLotId) {
        recordForStoreAndLot(storeId, itemId, itemName, type, delta, before, after, reference,
                inventoryLotId, null);
    }

    public void recordForStoreAndLot(String storeId, String itemId, String itemName, String type, int delta,
                                     int before, int after, String reference, Long inventoryLotId,
                                     String inventoryLotBatch) {
        if (delta == 0) return;
        repository.save(StockMovementEntity.builder()
                .storeId((storeId == null || storeId.isBlank()) ? StoreContext.DEFAULT_STORE_ID : storeId)
                .itemId(itemId)
                .itemName(itemName)
                .movementType(type)
                .quantityDelta(delta)
                .quantityBefore(before)
                .quantityAfter(after)
                .reference(reference)
                .inventoryLotId(inventoryLotId)
                .inventoryLotBatch(inventoryLotBatch)
                .build());
    }

    public List<StockMovementEntity> recent(String itemId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        PageRequest page = PageRequest.of(0, safeLimit);
        String storeId = StoreContext.getStoreId();
        return itemId == null || itemId.isBlank()
                ? repository.findByStoreIdOrderByCreatedAtDesc(storeId, page)
                : repository.findByStoreIdAndItemIdOrderByCreatedAtDesc(storeId, itemId, page);
    }
}
