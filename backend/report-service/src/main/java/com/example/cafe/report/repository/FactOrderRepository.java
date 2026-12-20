package com.example.cafe.report.repository;

import com.example.cafe.report.entity.FactOrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface FactOrderRepository extends JpaRepository<FactOrderEntity, Long> {

    @Query("""
            SELECT o FROM FactOrderEntity o
            WHERE o.status = 'COMPLETED'
              AND o.orderDate >= :from
              AND o.orderDate <= :to
            """)
    List<FactOrderEntity> findCompletedInRange(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("""
            SELECT o.customerId, MIN(o.orderDate)
            FROM FactOrderEntity o
            WHERE o.status = 'COMPLETED'
              AND o.customerId IN :customerIds
            GROUP BY o.customerId
            """)
    List<Object[]> findFirstCompletedDateByCustomers(@Param("customerIds") Collection<Long> customerIds);
}
