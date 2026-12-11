package in.hisabkitab.billingsoftware.specification;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

public class OrderSpecification {

    public static Specification<OrderEntity> search(
            String searchValue,
            String paymentMethod,
            String status,
            LocalDate fromDate,
            LocalDate toDate) {
        return searchForStore(StoreContext.getStoreId(), searchValue, paymentMethod, status, fromDate, toDate);
    }

    public static Specification<OrderEntity> searchForStore(
            String storeId,
            String searchValue,
            String paymentMethod,
            String status,
            LocalDate fromDate,
            LocalDate toDate) {

        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("storeId"), storeId));

            if (searchValue != null && !searchValue.isBlank()) {
                String pattern = "%" + searchValue.trim().toLowerCase() + "%";
                Predicate orderIdPred = cb.like(cb.lower(root.get("orderId")), pattern);
                Predicate customerPred = cb.like(cb.lower(root.get("customerName")), pattern);
                Predicate phonePred = cb.like(cb.lower(root.get("phoneNumber")), pattern);
                Predicate statusPred = cb.like(cb.lower(root.get("paymentDetails").get("status").as(String.class)), pattern);
                Predicate methodPred = cb.like(cb.lower(root.get("paymentMethod").as(String.class)), pattern);
                predicates.add(cb.or(orderIdPred, customerPred, phonePred, statusPred, methodPred));
            }

            if (paymentMethod != null && !paymentMethod.isBlank() && !"ALL".equalsIgnoreCase(paymentMethod)) {
                predicates.add(cb.equal(
                        cb.upper(root.get("paymentMethod").as(String.class)),
                        paymentMethod.trim().toUpperCase()));
            }

            if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
                predicates.add(cb.equal(
                        cb.upper(root.get("paymentDetails").get("status").as(String.class)),
                        status.trim().toUpperCase()));
            }

            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), fromDate.atStartOfDay()));
            }

            if (toDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), toDate.atTime(LocalTime.MAX)));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
