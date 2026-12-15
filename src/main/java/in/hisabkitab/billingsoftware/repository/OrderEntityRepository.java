package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OrderEntityRepository extends JpaRepository<OrderEntity, Long>, JpaSpecificationExecutor<OrderEntity> {

    Optional<OrderEntity> findByStoreIdAndClientOrderRef(String storeId, String clientOrderRef);

    @Query("""
            SELECT DISTINCT o FROM OrderEntity o
            JOIN o.items i
            WHERE LOWER(i.name) LIKE LOWER(CONCAT('%', :searchByItemName, '%'))
            """)
    Page<OrderEntity> findByItemName(@Param("searchByItemName") String searchByItemName, Pageable pageable);

    Optional<OrderEntity> findByOrderId(String orderId);

    Optional<OrderEntity> findByOrderIdAndStoreId(String orderId, String storeId);

    List<OrderEntity> findByStoreIdAndPhoneNumberOrderByCreatedAtDesc(String storeId, String phoneNumber);

    List<OrderEntity> findByStoreIdAndCustomerNameIgnoreCaseOrderByCreatedAtDesc(String storeId, String customerName);

    Optional<OrderEntity> findByPaymentDetailsRazorpayOrderId(String razorpayOrderId);

    List<OrderEntity> findAllByOrderByCreatedAtDesc();

    List<OrderEntity> findByPaymentDetailsStatusAndCreatedAtBefore(
            PaymentDetails.PaymentStatus status, LocalDateTime cutoff);

    List<OrderEntity> findByCreatedAtAfterOrderByCreatedAtDesc(LocalDateTime since);

    List<OrderEntity> findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(String storeId, LocalDateTime since);

    @Query("SELECT COALESCE(SUM(o.grandTotal), 0.0) FROM OrderEntity o WHERE o.createdAt >= :start AND o.createdAt < :end AND o.paymentDetails.status = 'COMPLETED'")
    Double sumSalesBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("SELECT COALESCE(SUM(o.grandTotal), 0.0) FROM OrderEntity o WHERE o.storeId = :storeId AND o.createdAt >= :start AND o.createdAt < :end AND o.paymentDetails.status = 'COMPLETED'")
    Double sumSalesBetweenForStore(@Param("storeId") String storeId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("SELECT COUNT(o) FROM OrderEntity o WHERE o.createdAt >= :start AND o.createdAt < :end AND o.paymentDetails.status = 'COMPLETED'")
    Long countOrdersBetween(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("SELECT COUNT(o) FROM OrderEntity o WHERE o.storeId = :storeId AND o.createdAt >= :start AND o.createdAt < :end AND o.paymentDetails.status = 'COMPLETED'")
    Long countOrdersBetweenForStore(@Param("storeId") String storeId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    @Query("SELECT COALESCE(SUM(o.grandTotal), 0.0) FROM OrderEntity o WHERE o.paymentDetails.status = 'COMPLETED'")
    Double sumTotalCompletedRevenue();

    @Query("SELECT COALESCE(SUM(o.grandTotal), 0.0) FROM OrderEntity o WHERE o.storeId = :storeId AND o.paymentDetails.status = 'COMPLETED'")
    Double sumTotalCompletedRevenueForStore(@Param("storeId") String storeId);

    @Query("SELECT o FROM OrderEntity o ORDER BY o.createdAt DESC")
    List<OrderEntity> findRecentOrders(Pageable pageable);

    @Query("SELECT o FROM OrderEntity o WHERE o.storeId = :storeId ORDER BY o.createdAt DESC")
    List<OrderEntity> findRecentOrdersForStore(@Param("storeId") String storeId, Pageable pageable);

    @Query("SELECT o FROM OrderEntity o WHERE o.paymentDetails.status = 'COMPLETED' ORDER BY o.createdAt ASC")
    List<OrderEntity> findAllCompletedOrders();

    @Query("SELECT o FROM OrderEntity o WHERE o.storeId = :storeId AND o.paymentDetails.status = 'COMPLETED' ORDER BY o.createdAt ASC")
    List<OrderEntity> findAllCompletedOrdersForStore(@Param("storeId") String storeId);
}
