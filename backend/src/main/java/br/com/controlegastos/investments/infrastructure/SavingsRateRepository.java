package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.SavingsRate;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface SavingsRateRepository extends JpaRepository<SavingsRate, LocalDate> {

    @Transactional
    @Modifying
    @Query(value = """
            INSERT INTO savings_rate (start_date, monthly_percent)
            VALUES (:startDate, :monthlyPercent)
            ON CONFLICT (start_date) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("startDate") LocalDate startDate,
                       @Param("monthlyPercent") BigDecimal monthlyPercent);
}
