package com.example.cafe.store.repository;

import com.example.cafe.store.entity.Reservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {
    List<Reservation> findByBranchIdAndStatusIn(Long branchId, Collection<String> statuses);

    List<Reservation> findByBranchIdAndStartAtBetweenOrderByStartAtAsc(Long branchId, Instant from, Instant to);

    List<Reservation> findByBranchIdOrderByStartAtDesc(Long branchId);

    List<Reservation> findByCustomerIdOrderByStartAtDesc(Long customerId);

    List<Reservation> findByStatusInAndStartAtBetween(Collection<String> statuses, Instant from, Instant to);

    List<Reservation> findByStatusInAndStartAtLessThanEqual(Collection<String> statuses, Instant cutoff);
}
