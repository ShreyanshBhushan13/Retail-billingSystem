package in.hisabkitab.billingsoftware.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PendingOrderCleanupJob {

    private final OrderService orderService;

    @Scheduled(fixedDelay = 300_000)
    public void cleanupExpiredPendingOrders() {
        int expired = orderService.expireStalePendingOrders();
        if (expired > 0) {
            log.info("Expired {} stale pending orders and restored inventory.", expired);
        }
    }
}
