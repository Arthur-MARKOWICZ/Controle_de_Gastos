package br.com.controlegastos.investments.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Rendimento mensal da poupança do período que começa em {@code startDate} (série 195 do BCB). */
@Entity
@Table(name = "savings_rate")
public class SavingsRate {

    @Id
    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "monthly_percent", nullable = false, precision = 9, scale = 6)
    private BigDecimal monthlyPercent;

    protected SavingsRate() {
    }

    public LocalDate startDate() {
        return startDate;
    }

    public BigDecimal monthlyPercent() {
        return monthlyPercent;
    }
}
