package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemEntity;
import in.hisabkitab.billingsoftware.io.InventoryReportResponse;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InventoryReportService {
    private final OrderEntityRepository orders;
    private final ItemRepository items;

    public InventoryReportResponse report(int days) {
        int period = Math.max(7, Math.min(365, days));
        LocalDateTime since = LocalDateTime.now().minusDays(period);
        String storeId = StoreContext.getStoreId();
        Map<String, ItemEntity> catalog = items.findActiveItemsByStoreId(storeId).stream()
                .collect(Collectors.toMap(ItemEntity::getItemId, item -> item, (a, b) -> a));
        Map<String, Totals> totals = new HashMap<>();
        for (OrderEntity order : orders.findAllCompletedOrdersForStore(storeId)) {
            if (order.getCreatedAt() == null || order.getCreatedAt().isBefore(since)) continue;
            for (OrderItemEntity line : order.getItems()) {
                if (line.getItemId() == null) continue;
                Totals aggregate = totals.computeIfAbsent(line.getItemId(), ignored -> new Totals());
                int qty = line.getQuantity() == null ? 0 : line.getQuantity();
                aggregate.units += qty;
                aggregate.revenue += (line.getPrice() == null ? 0 : line.getPrice()) * qty
                        + (line.getTaxAmount() == null ? 0 : line.getTaxAmount());
                if (aggregate.lastSold == null || order.getCreatedAt().isAfter(aggregate.lastSold)) aggregate.lastSold = order.getCreatedAt();
            }
        }
        List<InventoryReportResponse.ProductMovement> products = catalog.values().stream().map(item -> {
            Totals amount = totals.getOrDefault(item.getItemId(), new Totals());
            return InventoryReportResponse.ProductMovement.builder().itemId(item.getItemId()).itemName(item.getName())
                    .sku(item.getSku()).categoryName(item.getCategory() == null ? "Uncategorised" : item.getCategory().getName())
                    .unitsSold(amount.units).currentStock(item.getStockQuantity() == null ? 0 : item.getStockQuantity())
                    .revenue(amount.revenue).lastSoldAt(amount.lastSold == null ? null : amount.lastSold.toString()).build();
        }).toList();
        Comparator<InventoryReportResponse.ProductMovement> byUnits = Comparator.comparingInt(InventoryReportResponse.ProductMovement::getUnitsSold);
        List<InventoryReportResponse.ProductMovement> fast = products.stream().filter(p -> p.getUnitsSold() > 0)
                .sorted(byUnits.reversed()).limit(10).toList();
        List<InventoryReportResponse.ProductMovement> slow = products.stream().filter(p -> p.getUnitsSold() > 0)
                .sorted(byUnits).limit(10).toList();
        List<InventoryReportResponse.ProductMovement> dead = products.stream().filter(p -> p.getCurrentStock() > 0 && p.getUnitsSold() == 0)
                .sorted(Comparator.comparingInt(InventoryReportResponse.ProductMovement::getCurrentStock).reversed()).toList();

        Map<String, CategoryTotals> byCategory = new HashMap<>();
        for (InventoryReportResponse.ProductMovement product : products) {
            ItemEntity item = catalog.get(product.getItemId());
            String id = item.getCategory() == null ? "uncategorised" : String.valueOf(item.getCategory().getCategoryId());
            CategoryTotals aggregate = byCategory.computeIfAbsent(id, ignored -> new CategoryTotals(
                    id, product.getCategoryName()));
            aggregate.units += product.getUnitsSold(); aggregate.revenue += product.getRevenue();
        }
        List<InventoryReportResponse.CategorySales> categorySales = byCategory.values().stream()
                .map(c -> InventoryReportResponse.CategorySales.builder().categoryId(c.id).categoryName(c.name)
                        .unitsSold(c.units).revenue(c.revenue).build())
                .sorted(Comparator.comparingDouble(InventoryReportResponse.CategorySales::getRevenue).reversed()).toList();
        return InventoryReportResponse.builder().periodDays(period).categorySales(categorySales)
                .fastMoving(fast).slowMoving(slow).deadStock(dead).build();
    }

    private static class Totals { int units; double revenue; LocalDateTime lastSold; }
    private static class CategoryTotals { final String id, name; int units; double revenue; CategoryTotals(String id, String name) { this.id=id; this.name=name; } }
}
