package br.com.controlegastos.investments.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Degrau do CDI: valor diário constante (em %, como o BCB publica) desde {@code startDate} até o
 * início do período seguinte (ADR-0039). Dado de referência comum, sem titular; só é inserido.
 */
@Entity
@Table(name = "cdi_rate_period")
public class CdiRatePeriod {

    @Id
    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "daily_percent", nullable = false, precision = 9, scale = 6)
    private BigDecimal dailyPercent;

    protected CdiRatePeriod() {
    }

    public CdiRatePeriod(LocalDate startDate, BigDecimal dailyPercent) {
        this.startDate = startDate;
        this.dailyPercent = dailyPercent;
    }

    public LocalDate startDate() {
        return startDate;
    }

    public BigDecimal dailyPercent() {
        return dailyPercent;
    }
}
