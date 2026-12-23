package com.example.cafe.payment.service;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Lớp thuần tách bill theo phương pháp Largest Remainder (phần dư lớn nhất) — B6.5, U5.
 * Đảm bảo sum(bill.amount) == order.total với mọi số người và số tiền (dùng BigInteger tránh sai số dấu phẩy động).
 */
public final class BillSplitter {
    private BillSplitter() {}

    /**
     * Tách tổng tiền đơn hàng (sau khi trừ giảm giá voucher + điểm và cộng phí giao)
     * theo tỷ lệ subtotal từng nhóm bill bằng phương pháp phần dư lớn nhất.
     *
     * @param groupSubtotals subtotal từng nhóm (>= 0, không rỗng)
     * @param voucherDiscount giảm giá voucher
     * @param pointsDiscount  giảm giá điểm
     * @param deliveryFee     phí giao hàng
     * @param orderTotal      tổng tiền cuối cùng của đơn (>= 0)
     * @return danh sách số tiền từng bill có tổng bằng chính xác orderTotal
     */
    public static List<Long> split(List<Long> groupSubtotals,
                                   long voucherDiscount,
                                   long pointsDiscount,
                                   long deliveryFee,
                                   long orderTotal) {
        validateSubtotals(groupSubtotals);
        if (orderTotal < 0) {
            throw new IllegalArgumentException("Tổng tiền đơn hàng không được âm");
        }
        return allocateLargestRemainder(orderTotal, groupSubtotals);
    }

    /**
     * Tách bill tự tính orderTotal = max(0, sum(groupSubtotals) - totalDiscount + deliveryFee).
     */
    public static List<Long> split(List<Long> groupSubtotals, long totalDiscount, long deliveryFee) {
        validateSubtotals(groupSubtotals);
        long subtotal = 0L;
        for (Long s : groupSubtotals) {
            subtotal += s;
        }
        long orderTotal = Math.max(0L, subtotal - totalDiscount + deliveryFee);
        return allocateLargestRemainder(orderTotal, groupSubtotals);
    }

    /**
     * Phân bổ chính xác totalAmount theo trọng số weights bằng phương pháp Largest Remainder.
     * Nếu tổng trọng số bằng 0, chia đều theo số nhóm.
     */
    public static List<Long> allocateLargestRemainder(long totalAmount, List<Long> weights) {
        validateSubtotals(weights);
        if (totalAmount < 0) {
            throw new IllegalArgumentException("Số tiền cần phân bổ không được âm");
        }
        int n = weights.size();
        if (totalAmount == 0L) {
            List<Long> zeros = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                zeros.add(0L);
            }
            return zeros;
        }

        long weightSum = 0L;
        for (Long w : weights) {
            weightSum += w;
        }

        BigInteger totalBi = BigInteger.valueOf(totalAmount);
        BigInteger denomBi = weightSum > 0L ? BigInteger.valueOf(weightSum) : BigInteger.valueOf(n);

        long[] floors = new long[n];
        BigInteger[] remainders = new BigInteger[n];
        long floorSum = 0L;

        for (int i = 0; i < n; i++) {
            long effectiveWeight = weightSum > 0L ? weights.get(i) : 1L;
            BigInteger[] qr = totalBi.multiply(BigInteger.valueOf(effectiveWeight)).divideAndRemainder(denomBi);
            floors[i] = qr[0].longValueExact();
            remainders[i] = qr[1];
            floorSum += floors[i];
        }

        long leftover = totalAmount - floorSum;
        List<Integer> order = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            order.add(i);
        }
        order.sort(Comparator
                .<Integer, BigInteger>comparing(i -> remainders[i], Comparator.reverseOrder())
                .thenComparingInt(Integer::intValue));

        for (int k = 0; k < leftover; k++) {
            floors[order.get(k)] += 1L;
        }

        List<Long> result = new ArrayList<>(n);
        for (long f : floors) {
            result.add(f);
        }
        return result;
    }

    private static void validateSubtotals(List<Long> subtotals) {
        if (subtotals == null || subtotals.isEmpty()) {
            throw new IllegalArgumentException("Danh sách nhóm bill không được rỗng");
        }
        for (Long s : subtotals) {
            if (s == null || s < 0) {
                throw new IllegalArgumentException("Subtotal từng nhóm không được âm hoặc null");
            }
        }
    }
}
