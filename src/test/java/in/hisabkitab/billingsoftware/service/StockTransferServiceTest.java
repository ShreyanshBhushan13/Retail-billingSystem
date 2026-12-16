package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.InventoryLotEntity;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemLotAllocationEntity;
import in.hisabkitab.billingsoftware.entity.StockTransferEntity;
import in.hisabkitab.billingsoftware.entity.StockTransferLineEntity;
import in.hisabkitab.billingsoftware.entity.StockTransferLotEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.repository.InventoryLotRepository;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.StockTransferRepository;
import in.hisabkitab.billingsoftware.repository.StoreSettingsRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StockTransferServiceTest {
    @Mock private StockTransferRepository transferRepository;
    @Mock private ItemRepository itemRepository;
    @Mock private InventoryLotRepository inventoryLotRepository;
    @Mock private StoreSettingsRepository storeSettingsRepository;
    @Mock private InventoryLotService inventoryLotService;
    @Mock private ItemService itemService;
    @Mock private AuditLogService auditLogService;
    @InjectMocks private StockTransferService service;

    @BeforeEach
    void setUp() { StoreContext.setStoreId("store-source"); }

    @AfterEach
    void clearStoreContext() { StoreContext.clear(); }

    @Test
    void dispatchRejectsInsufficientStockWithoutChangingTransferStatus() {
        ItemEntity sourceItem = ItemEntity.builder().itemId("source-item").name("Tea").stockQuantity(3).build();
        StockTransferEntity transfer = transfer("APPROVED", "store-source", "store-destination", line(9, 0, 0));
        when(transferRepository.findByTransferNumber("TR-TEST-0001")).thenReturn(Optional.of(transfer));
        when(itemRepository.findByItemIdAndStoreIdForUpdate("source-item", "store-source"))
                .thenReturn(Optional.of(sourceItem));

        assertThrows(BusinessException.class, () -> service.dispatch("TR-TEST-0001"));

        assertEquals("APPROVED", transfer.getStatus());
        assertEquals(3, sourceItem.getStockQuantity());
        verify(inventoryLotService, never()).allocateFefo(anyString(), any(), anyInt(), anyInt(), anyString(), anyString());
    }

    @Test
    void dispatchDeductsSourceStockAndCapturesLotForReceipt() {
        StoreContext.setStoreId("store-source");
        ItemEntity sourceItem = ItemEntity.builder().itemId("source-item").name("Tea").stockQuantity(10).build();
        StockTransferLineEntity line = line(4, 0, 0);
        StockTransferEntity transfer = transfer("APPROVED", "store-source", "store-destination", line);
        InventoryLotEntity lot = InventoryLotEntity.builder().id(21L).batchNumber("B-12")
                .expiryDate(LocalDate.of(2028, 1, 1)).unitCost(new BigDecimal("4.25")).quantity(6).build();
        when(transferRepository.findByTransferNumber("TR-TEST-0001")).thenReturn(Optional.of(transfer));
        when(itemRepository.findByItemIdAndStoreIdForUpdate("source-item", "store-source"))
                .thenReturn(Optional.of(sourceItem));
        when(inventoryLotService.allocateFefo("store-source", sourceItem, 4, 10, "TR-TEST-0001", "TRANSFER_DISPATCH"))
                .thenReturn(List.of(OrderItemLotAllocationEntity.builder().inventoryLotId(21L).quantity(4).build()));
        when(inventoryLotRepository.findById(21L)).thenReturn(Optional.of(lot));
        when(transferRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        StockTransferEntity result = service.dispatch("TR-TEST-0001");

        assertEquals("IN_TRANSIT", result.getStatus());
        assertEquals(6, sourceItem.getStockQuantity());
        assertEquals(4, line.getDispatchedQuantity());
        assertEquals("B-12", line.getLots().get(0).getBatchNumber());
        assertEquals(LocalDate.of(2028, 1, 1), line.getLots().get(0).getExpiryDate());
    }

    @Test
    void partialReceiptAddsOnlyReceivedUnitsAndKeepsRemainingInTransit() {
        StoreContext.setStoreId("store-destination");
        StockTransferLotEntity lot = StockTransferLotEntity.builder().batchNumber("B-12")
                .expiryDate(LocalDate.of(2028, 1, 1)).unitCost(new BigDecimal("4.25"))
                .dispatchedQuantity(8).receivedQuantity(0).build();
        StockTransferLineEntity line = line(8, 8, 0);
        line.setDestinationItemId("destination-item");
        line.setLots(new ArrayList<>(List.of(lot)));
        StockTransferEntity transfer = transfer("IN_TRANSIT", "store-source", "store-destination", line);
        ItemEntity destinationItem = ItemEntity.builder().itemId("destination-item").name("Tea").stockQuantity(2).build();
        when(transferRepository.findByTransferNumber("TR-TEST-0001")).thenReturn(Optional.of(transfer));
        when(itemRepository.findByItemIdAndStoreIdForUpdate("destination-item", "store-destination"))
                .thenReturn(Optional.of(destinationItem));
        when(transferRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var request = new in.hisabkitab.billingsoftware.io.StockTransferActionRequest();
        var receipt = new in.hisabkitab.billingsoftware.io.StockTransferActionRequest.Line();
        receipt.setLineId(101L);
        receipt.setReceivedQuantity(3);
        request.setLines(List.of(receipt));

        StockTransferEntity result = service.receive("TR-TEST-0001", request);

        assertEquals("PARTIALLY_RECEIVED", result.getStatus());
        assertEquals(3, line.getReceivedQuantity());
        assertEquals(3, lot.getReceivedQuantity());
        verify(itemService).receiveStock(argThat(receiptLines -> receiptLines.size() == 1
                && receiptLines.get(0).getQuantity() == 3
                && "B-12".equals(receiptLines.get(0).getBatchNumber())), eq("TRANSFER_RECEIPT"), eq("TR-TEST-0001"));
    }

    @Test
    void receiptCannotExceedDispatchedQuantity() {
        StoreContext.setStoreId("store-destination");
        StockTransferLineEntity line = line(5, 5, 4);
        line.setDestinationItemId("destination-item");
        line.setLots(new ArrayList<>(List.of(StockTransferLotEntity.builder()
                .dispatchedQuantity(5).receivedQuantity(4).build())));
        StockTransferEntity transfer = transfer("PARTIALLY_RECEIVED", "store-source", "store-destination", line);
        when(transferRepository.findByTransferNumber("TR-TEST-0001")).thenReturn(Optional.of(transfer));
        var request = new in.hisabkitab.billingsoftware.io.StockTransferActionRequest();
        var receipt = new in.hisabkitab.billingsoftware.io.StockTransferActionRequest.Line();
        receipt.setLineId(101L);
        receipt.setReceivedQuantity(2);
        request.setLines(List.of(receipt));

        assertThrows(BusinessException.class, () -> service.receive("TR-TEST-0001", request));

        verify(itemRepository, never()).findByItemIdAndStoreIdForUpdate(anyString(), anyString());
        verify(itemService, never()).receiveStock(anyList(), anyString(), anyString());
    }

    @Test
    void sourceStoreCannotApproveItsOwnOutgoingRequest() {
        StockTransferEntity transfer = transfer("REQUESTED", "store-source", "store-destination", line(4, 0, 0));
        when(transferRepository.findByTransferNumber("TR-TEST-0001")).thenReturn(Optional.of(transfer));

        var request = new in.hisabkitab.billingsoftware.io.StockTransferActionRequest();
        assertThrows(ResourceNotFoundException.class, () -> service.approve("TR-TEST-0001", request));
        verify(transferRepository, never()).save(any());
    }

    private StockTransferEntity transfer(String status, String sourceStore, String destinationStore, StockTransferLineEntity line) {
        return StockTransferEntity.builder().transferNumber("TR-TEST-0001").sourceStoreId(sourceStore)
                .destinationStoreId(destinationStore).sourceStoreCode("SRC-01").destinationStoreCode("DST-01")
                .sourceShopName("Source").destinationShopName("Destination").status(status)
                .lines(new ArrayList<>(List.of(line))).build();
    }

    private StockTransferLineEntity line(int requested, int dispatched, int received) {
        return StockTransferLineEntity.builder().id(101L).sourceItemId("source-item")
                .sourceItemName("Tea").requestedQuantity(requested).dispatchedQuantity(dispatched)
                .receivedQuantity(received).lots(new ArrayList<>()).build();
    }
}
