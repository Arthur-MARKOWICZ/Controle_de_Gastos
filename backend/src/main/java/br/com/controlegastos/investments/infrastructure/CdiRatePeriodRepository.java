package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.CdiRatePeriod;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface CdiRatePeriodRepository extends JpaRepository<CdiRatePeriod, LocalDate> {

    /** Insere o degrau; repetir a mesma data não duplica nem altera o existente (ADR-0039). */
    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO cdi_rate_period (start_date, daily_percent)
            VALUES (:startDate, :dailyPercent)
            ON CONFLICT (start_date) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("startDate") LocalDate startDate, @Param("dailyPercent") BigDecimal dailyPercent);
}
