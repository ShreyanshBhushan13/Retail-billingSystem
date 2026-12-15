package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.InventoryLotEntity;
import in.hisabkitab.billingsoftware.entity.StockTransferEntity;
import in.hisabkitab.billingsoftware.entity.StockTransferLineEntity;
import in.hisabkitab.billingsoftware.entity.StockTransferLotEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemLotAllocationEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.StockTransferActionRequest;
import in.hisabkitab.billingsoftware.io.StockTransferRequest;
import in.hisabkitab.billingsoftware.io.StockReceiptLine;
import in.hisabkitab.billingsoftware.io.StoreOptionResponse;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.InventoryLotRepository;
import in.hisabkitab.billingsoftware.repository.StockTransferRepository;
import in.hisabkitab.billingsoftware.repository.StoreSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockTransferService {
    private static final String REQUESTED = "REQUESTED";
    private static final String APPROVED = "APPROVED";
    private static final String IN_TRANSIT = "IN_TRANSIT";
    private static final String PARTIALLY_RECEIVED = "PARTIALLY_RECEIVED";
    private static final String RECEIVED = "RECEIVED";
    private static final String REJECTED = "REJECTED";
    private static final String CANCELLED = "CANCELLED";

    private final StockTransferRepository transferRepository;
    private final ItemRepository itemRepository;
    private final InventoryLotRepository inventoryLotRepository;
    private final StoreSettingsRepository storeSettingsRepository;
    private final InventoryLotService inventoryLotService;
    private final ItemService itemService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<StoreOptionResponse> storeOptions() {
        String activeStoreId = StoreContext.getStoreId();
        return storeSettingsRepository.findAll().stream()
                .filter(store -> !activeStoreId.equals(store.getStoreId()))
                .sorted(Comparator.comparing(StoreSettingsEntity::getShopName,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .map(store -> new StoreOptionResponse(store.getStoreCode(),
                        store.getShopName() == null ? store.getStoreCode() : store.getShopName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StockTransferEntity> list() {
        return transferRepository.findAllForStore(StoreContext.getStoreId());
    }

    @Transactional
    public StockTransferEntity request(StockTransferRequest request) {
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new BusinessException("Add at least one product to the transfer");
        }
        String sourceStoreId = StoreContext.getStoreId();
        StoreSettingsEntity source = requireStore(sourceStoreId);
        StoreSettingsEntity destination = storeSettingsRepository.findByStoreCodeIgnoreCase(
                        request.getDestinationStoreCode() == null ? "" : request.getDestinationStoreCode().trim())
                .orElseThrow(() -> new ResourceNotFoundException("Destination store not found"));
        if (sourceStoreId.equals(destination.getStoreId())) {
            throw new BusinessException("Choose a different destination store");
        }

        Set<String> itemIds = new HashSet<>();
        List<StockTransferLineEntity> lines = new ArrayList<>();
        for (StockTransferRequest.Line requestedLine : request.getLines()) {
            if (requestedLine == null || requestedLine.getQuantity() == null || requestedLine.getQuantity() <= 0) {
                throw new BusinessException("Every transfer quantity must be greater than zero");
            }
            if (requestedLine.getSourceItemId() == null || !itemIds.add(requestedLine.getSourceItemId())) {
                throw new BusinessException("Each product can appear only once in a transfer");
            }
            ItemEntity item = itemRepository.findByItemIdAndStoreId(requestedLine.getSourceItemId(), sourceStoreId)
                    .orElseThrow(() -> new ResourceNotFoundException("Source product not found"));
            if (Boolean.TRUE.equals(item.getArchived())) {
                throw new BusinessException("Restore archived products before transferring them");
            }
            lines.add(StockTransferLineEntity.builder()
                    .sourceItemId(item.getItemId())
                    .sourceItemName(item.getName())
                    .sku(item.getSku())
                    .requestedQuantity(requestedLine.getQuantity())
                    .dispatchedQuantity(0)
                    .receivedQuantity(0)
                    .build());
        }

        String transferNumber = "TR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        StockTransferEntity transfer = StockTransferEntity.builder()
                .transferNumber(transferNumber)
                .sourceStoreId(sourceStoreId)
                .sourceStoreCode(source.getStoreCode())
                .sourceShopName(source.getShopName())
                .destinationStoreId(destination.getStoreId())
                .destinationStoreCode(destination.getStoreCode())
                .destinationShopName(destination.getShopName())
                .status(REQUESTED)
                .requestedBy(auditLogService.currentActor())
                .notes(cleanNotes(request.getNotes()))
                .lines(lines)
                .build();
        transfer = transferRepository.save(transfer);
        auditLogService.logForStore(sourceStoreId, "REQUEST_STOCK_TRANSFER", "STOCK_TRANSFER", transferNumber,
                "Requested transfer to " + destination.getStoreCode());
        auditLogService.logForStore(destination.getStoreId(), "STOCK_TRANSFER_REQUESTED", "STOCK_TRANSFER", transferNumber,
                "Transfer requested from " + source.getStoreCode());
        return transfer;
    }

    @Transactional
    public StockTransferEntity approve(String number, StockTransferActionRequest request) {
        String storeId = StoreContext.getStoreId();
        StockTransferEntity transfer = requireTransfer(number);
        requireDestination(transfer, storeId);
        requireStatus(transfer, REQUESTED);
        if (request == null || request.getLines() == null || request.getLines().size() != transfer.getLines().size()) {
            throw new BusinessException("Map every transfer line to a product in this store");
        }
        Set<Long> mappedLines = new HashSet<>();
        Set<String> mappedItems = new HashSet<>();
        for (StockTransferActionRequest.Line mapping : request.getLines()) {
            if (mapping == null || mapping.getLineId() == null || mapping.getDestinationItemId() == null
                    || !mappedLines.add(mapping.getLineId()) || !mappedItems.add(mapping.getDestinationItemId())) {
                throw new BusinessException("Select a different destination product for each transfer line");
            }
            StockTransferLineEntity line = transfer.getLines().stream()
                    .filter(candidate -> candidate.getId().equals(mapping.getLineId()))
                    .findFirst().orElseThrow(() -> new BusinessException("Transfer line does not belong to this request"));
            ItemEntity destinationItem = itemRepository.findByItemIdAndStoreId(mapping.getDestinationItemId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Mapped destination product not found"));
            if (Boolean.TRUE.equals(destinationItem.getArchived())) {
                throw new BusinessException("Restore archived destination products before mapping them");
            }
            line.setDestinationItemId(destinationItem.getItemId());
        }
        transfer.setStatus(APPROVED);
        transfer.setApprovedBy(auditLogService.currentActor());
        if (request.getNotes() != null) transfer.setNotes(cleanNotes(request.getNotes()));
        transfer = transferRepository.save(transfer);
        auditLogService.logForStore(storeId, "APPROVE_STOCK_TRANSFER", "STOCK_TRANSFER", number,
                "Approved transfer and mapped destination products");
        auditLogService.logForStore(transfer.getSourceStoreId(), "STOCK_TRANSFER_APPROVED", "STOCK_TRANSFER", number,
                "Destination store approved transfer");
        return transfer;
    }

    @Transactional
    public StockTransferEntity reject(String number, String notes) {
        String storeId = StoreContext.getStoreId();
        StockTransferEntity transfer = requireTransfer(number);
        requireDestination(transfer, storeId);
        requireStatus(transfer, REQUESTED);
        transfer.setStatus(REJECTED);
        if (notes != null) transfer.setNotes(cleanNotes(notes));
        transfer = transferRepository.save(transfer);
        auditLogService.logForStore(storeId, "REJECT_STOCK_TRANSFER", "STOCK_TRANSFER", number,
                "Rejected transfer request");
        auditLogService.logForStore(transfer.getSourceStoreId(), "STOCK_TRANSFER_REJECTED", "STOCK_TRANSFER", number,
                "Destination store rejected transfer request");
        return transfer;
    }

    @Transactional
    public StockTransferEntity dispatch(String number) {
        String storeId = StoreContext.getStoreId();
        StockTransferEntity transfer = requireTransfer(number);
        requireSource(transfer, storeId);
        requireStatus(transfer, APPROVED);
        for (StockTransferLineEntity line : transfer.getLines()) {
            ItemEntity item = itemRepository.findByItemIdAndStoreIdForUpdate(line.getSourceItemId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Source product not found: " + line.getSourceItemId()));
            if (Boolean.TRUE.equals(item.getArchived())) {
                throw new BusinessException("Restore archived products before dispatching them");
            }
            int before = item.getStockQuantity() == null ? 0 : item.getStockQuantity();
            int quantity = line.getRequestedQuantity();
            if (before < quantity) {
                throw new BusinessException("Insufficient stock for " + item.getName() + ". Available: " + before);
            }
            List<OrderItemLotAllocationEntity> allocations = inventoryLotService.allocateFefo(
                    storeId, item, quantity, before, number, "TRANSFER_DISPATCH");
            line.getLots().clear();
            for (OrderItemLotAllocationEntity allocation : allocations) {
                InventoryLotEntity lot = inventoryLotRepository.findById(allocation.getInventoryLotId())
                        .orElseThrow(() -> new IllegalStateException("A source inventory lot could not be found"));
                line.getLots().add(StockTransferLotEntity.builder()
                        .batchNumber(lot.getBatchNumber())
                        .expiryDate(lot.getExpiryDate())
                        .unitCost(lot.getUnitCost())
                        .dispatchedQuantity(allocation.getQuantity())
                        .receivedQuantity(0)
                        .build());
            }
            item.setStockQuantity(before - quantity);
            itemRepository.save(item);
            line.setDispatchedQuantity(quantity);
        }
        transfer.setStatus(IN_TRANSIT);
        transfer.setDispatchedBy(auditLogService.currentActor());
        transfer = transferRepository.save(transfer);
        auditLogService.logForStore(storeId, "DISPATCH_STOCK_TRANSFER", "STOCK_TRANSFER", number,
                "Dispatched stock to " + transfer.getDestinationStoreCode());
        auditLogService.logForStore(transfer.getDestinationStoreId(), "STOCK_TRANSFER_DISPATCHED", "STOCK_TRANSFER", number,
                "Source store dispatched transfer");
        return transfer;
    }

    @Transactional
    public StockTransferEntity receive(String number, StockTransferActionRequest request) {
        String storeId = StoreContext.getStoreId();
        StockTransferEntity transfer = requireTransfer(number);
        requireDestination(transfer, storeId);
        if (!IN_TRANSIT.equals(transfer.getStatus()) && !PARTIALLY_RECEIVED.equals(transfer.getStatus())) {
            throw new BusinessException("Only dispatched transfers can be received");
        }
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new BusinessException("Enter at least one received quantity");
        }
        Set<Long> receivedLineIds = new HashSet<>();
        for (StockTransferActionRequest.Line receipt : request.getLines()) {
            if (receipt == null || receipt.getLineId() == null || receipt.getReceivedQuantity() == null
                    || receipt.getReceivedQuantity() <= 0 || !receivedLineIds.add(receipt.getLineId())) {
                throw new BusinessException("Received quantities must be positive and each line can appear once");
            }
            StockTransferLineEntity line = transfer.getLines().stream()
                    .filter(candidate -> candidate.getId().equals(receipt.getLineId()))
                    .findFirst().orElseThrow(() -> new BusinessException("Transfer line does not belong to this request"));
            int nextReceived = line.getReceivedQuantity() + receipt.getReceivedQuantity();
            if (nextReceived > line.getDispatchedQuantity()) {
                throw new BusinessException("Received quantity cannot exceed dispatched quantity for " + line.getSourceItemName());
            }
            ItemEntity destinationItem = itemRepository.findByItemIdAndStoreIdForUpdate(line.getDestinationItemId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Mapped destination product no longer exists"));
            int remainingToReceive = receipt.getReceivedQuantity();
            List<StockReceiptLine> receiptLots = new ArrayList<>();
            for (StockTransferLotEntity lot : line.getLots()) {
                if (remainingToReceive == 0) break;
                int stillInTransit = lot.getDispatchedQuantity() - lot.getReceivedQuantity();
                int lotReceipt = Math.min(stillInTransit, remainingToReceive);
                if (lotReceipt <= 0) continue;
                receiptLots.add(toReceiptLine(destinationItem.getItemId(), lotReceipt, lot.getUnitCost(),
                        lot.getBatchNumber(), lot.getExpiryDate()));
                lot.setReceivedQuantity(lot.getReceivedQuantity() + lotReceipt);
                remainingToReceive -= lotReceipt;
            }
            if (remainingToReceive != 0) throw new BusinessException("Received quantity exceeds the dispatched lot quantities");
            itemService.receiveStock(receiptLots, "TRANSFER_RECEIPT", number);
            line.setReceivedQuantity(nextReceived);
        }
        boolean allReceived = transfer.getLines().stream()
                .allMatch(line -> line.getReceivedQuantity().equals(line.getDispatchedQuantity()));
        transfer.setStatus(allReceived ? RECEIVED : PARTIALLY_RECEIVED);
        transfer.setLastReceivedBy(auditLogService.currentActor());
        if (request.getNotes() != null) transfer.setNotes(cleanNotes(request.getNotes()));
        transfer = transferRepository.save(transfer);
        auditLogService.logForStore(storeId, "RECEIVE_STOCK_TRANSFER", "STOCK_TRANSFER", number,
                (allReceived ? "Completed" : "Partially received") + " transfer from " + transfer.getSourceStoreCode());
        auditLogService.logForStore(transfer.getSourceStoreId(), "STOCK_TRANSFER_RECEIVED", "STOCK_TRANSFER", number,
                "Destination store recorded a " + (allReceived ? "complete" : "partial") + " receipt");
        return transfer;
    }

    @Transactional
    public StockTransferEntity cancel(String number) {
        String storeId = StoreContext.getStoreId();
        StockTransferEntity transfer = requireTransfer(number);
        requireSource(transfer, storeId);
        if (!REQUESTED.equals(transfer.getStatus()) && !APPROVED.equals(transfer.getStatus())) {
            throw new BusinessException("Only requested or approved transfers can be cancelled");
        }
        transfer.setStatus(CANCELLED);
        transfer = transferRepository.save(transfer);
        auditLogService.logForStore(storeId, "CANCEL_STOCK_TRANSFER", "STOCK_TRANSFER", number,
                "Cancelled transfer before dispatch");
        auditLogService.logForStore(transfer.getDestinationStoreId(), "STOCK_TRANSFER_CANCELLED", "STOCK_TRANSFER", number,
                "Source store cancelled transfer before dispatch");
        return transfer;
    }

    private StockReceiptLine toReceiptLine(String itemId, int quantity, java.math.BigDecimal unitCost,
                                          String batchNumber, java.time.LocalDate expiryDate) {
        StockReceiptLine receipt = new StockReceiptLine();
        receipt.setItemId(itemId);
        receipt.setQuantity(quantity);
        receipt.setUnitCost(unitCost);
        receipt.setBatchNumber(batchNumber);
        receipt.setExpiryDate(expiryDate);
        return receipt;
    }

    private StockTransferEntity requireTransfer(String number) {
        return transferRepository.findByTransferNumber(number)
                .orElseThrow(() -> new ResourceNotFoundException("Stock transfer not found: " + number));
    }

    private StoreSettingsEntity requireStore(String storeId) {
        return storeSettingsRepository.findByStoreId(storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Store not found"));
    }

    private void requireSource(StockTransferEntity transfer, String storeId) {
        if (!transfer.getSourceStoreId().equals(storeId)) throw new ResourceNotFoundException("Stock transfer not found");
    }

    private void requireDestination(StockTransferEntity transfer, String storeId) {
        if (!transfer.getDestinationStoreId().equals(storeId)) throw new ResourceNotFoundException("Stock transfer not found");
    }

    private void requireStatus(StockTransferEntity transfer, String expected) {
        if (!expected.equals(transfer.getStatus())) {
            throw new BusinessException("Transfer must be " + expected.toLowerCase().replace('_', ' ') + " to perform this action");
        }
    }

    private String cleanNotes(String notes) {
        if (notes == null || notes.isBlank()) return null;
        if (notes.trim().length() > 500) throw new BusinessException("Transfer notes cannot exceed 500 characters");
        return notes.trim();
    }
}
