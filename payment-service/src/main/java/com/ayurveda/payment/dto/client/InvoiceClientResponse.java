package com.ayurveda.payment.dto.client;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Minimal invoice fields from billing-service used by payment-service. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceClientResponse {

    private UUID id;
    private BigDecimal leftAmount;
    private BigDecimal totalAmount;
    private BigDecimal paidAmount;
    private List<InvoiceItemResponse> items;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InvoiceItemResponse {
        private UUID id;
        private String itemName;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal amount;
        private UUID medicineId;
        private UUID assignedTherapistId;
        private String assignedTherapistName;
        private LocalDate scheduleDate;
        private LocalTime scheduleTime;
        private Integer sessionDuration;
        private Integer sessionFrequency;
    }
}
