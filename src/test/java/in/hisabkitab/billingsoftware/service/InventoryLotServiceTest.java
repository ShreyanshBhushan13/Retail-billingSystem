package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.entity.InventoryLotEntity;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.exception.InsufficientStockException;
import in.hisabkitab.billingsoftware.repository.InventoryLotRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryLotServiceTest {
    @Mock private InventoryLotRepository lotRepository;
    @Mock private StockMovementService stockMovementService;
    @InjectMocks private InventoryLotService inventoryLotService;

    private ItemEntity item() {
        return ItemEntity.builder().itemId("item-1").storeId("store-a").name("Medicine")
                .baseUnit("tablet").stockQuantity(9).build();
    }

    @Test
    void allocateFefoConsumesEarliestExpiryAcrossLotsAndWritesLotLedger() {
        InventoryLotEntity first = InventoryLotEntity.builder().id(1L).storeId("store-a").itemId("item-1")
                .batchNumber("B-1").expiryDate(LocalDate.now().plusDays(3)).quantity(2).build();
        InventoryLotEntity next = InventoryLotEntity.builder().id(2L).storeId("store-a").itemId("item-1")
                .batchNumber("B-2").expiryDate(LocalDate.now().plusDays(30)).quantity(7).build();
        when(lotRepository.findAvailableForUpdate("store-a", "item-1", LocalDate.now())).thenReturn(List.of(first, next));

        var allocated = inventoryLotService.allocateFefo("store-a", item(), 5, 9, "ORD-1");

        assertEquals(2, allocated.size());
        assertEquals(2, allocated.get(0).getQuantity());
        assertEquals(3, allocated.get(1).getQuantity());
        assertEquals(0, first.getQuantity());
        assertEquals(4, next.getQuantity());
        verify(stockMovementService).recordForStoreAndLot("store-a", "item-1", "Medicine", "SALE", -2, 9, 7, "ORD-1", 1L, "B-1");
        verify(stockMovementService).recordForStoreAndLot("store-a", "item-1", "Medicine", "SALE", -3, 7, 4, "ORD-1", 2L, "B-2");
    }

    @Test
    void allocateFefoRejectsWhenOnlyExpiredOrInsufficientLotsRemain() {
        when(lotRepository.findAvailableForUpdate("store-a", "item-1", LocalDate.now())).thenReturn(List.of(
                InventoryLotEntity.builder().id(3L).storeId("store-a").itemId("item-1").quantity(1).build()));

        assertThrows(InsufficientStockException.class,
                () -> inventoryLotService.allocateFefo("store-a", item(), 2, 9, "ORD-2"));
        verify(lotRepository, never()).save(any());
    }

    @Test
    void restoreAllocationsReturnsQuantitiesToTheirOriginalLots() {
        InventoryLotEntity lot = InventoryLotEntity.builder().id(1L).storeId("store-a").itemId("item-1")
                .quantity(0).build();
        when(lotRepository.findById(1L)).thenReturn(Optional.of(lot));
        when(lotRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        int restored = inventoryLotService.restoreAllocations("store-a", item(),
                List.of(in.hisabkitab.billingsoftware.entity.OrderItemLotAllocationEntity.builder()
                        .inventoryLotId(1L).quantity(2).build()), 5, "ORD-3", "SALE_REVERSAL");

        assertEquals(2, restored);
        assertEquals(2, lot.getQuantity());
        verify(stockMovementService).recordForStoreAndLot("store-a", "item-1", "Medicine", "SALE_REVERSAL", 2, 5, 7, "ORD-3", 1L, null);
    }

    @Test
    void restoreAllocationsCannotCrossStoreBoundaries() {
        InventoryLotEntity foreignLot = InventoryLotEntity.builder().id(1L).storeId("store-b").itemId("item-1")
                .quantity(2).build();
        when(lotRepository.findById(1L)).thenReturn(Optional.of(foreignLot));

        assertThrows(IllegalStateException.class, () -> inventoryLotService.restoreAllocations("store-a", item(),
                List.of(in.hisabkitab.billingsoftware.entity.OrderItemLotAllocationEntity.builder()
                        .inventoryLotId(1L).quantity(1).build()), 4, "ORD-4", "SALE_REVERSAL"));
    }
}
