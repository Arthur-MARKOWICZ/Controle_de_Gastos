package br.com.controlegastos.sharing.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Divisão determinística da meta (design.md, decisão 3). Contrato esperado:
 * {@code SplitCalculator.allocate(Money target, Map<UUID, Money> weights)} devolve a parte de cada chave,
 * em duas casas, com soma exatamente igual a {@code target}; o resto de centavos vai ao maior peso.
 * Pesos iguais (EQUAL) usam o mesmo critério com peso 1 para cada um.
 */
class SplitCalculatorTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private Map<UUID, Money> weights(Object... pairs) {
        Map<UUID, Money> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((UUID) pairs[i], Money.brl((String) pairs[i + 1]));
        return map;
    }

    private Money sum(Map<UUID, Money> shares) {
        return shares.values().stream().reduce(Money.zero(), Money::add);
    }

    @Test
    void proportionalSplitOfTwoMembers() {
        Map<UUID, Money> shares = SplitCalculator.allocate(Money.brl("1000.00"), weights(A, "6000.00", B, "4000.00"));

        assertThat(shares.get(A)).isEqualTo(Money.brl("600.00"));
        assertThat(shares.get(B)).isEqualTo(Money.brl("400.00"));
    }

    @Test
    void sharesSumExactlyToTargetWithFractionalCents() {
        Map<UUID, Money> shares = SplitCalculator.allocate(Money.brl("100.00"),
                weights(A, "3333.00", B, "3333.00", C, "3334.00"));

        assertThat(sum(shares)).isEqualTo(Money.brl("100.00"));
        shares.values().forEach(share -> assertThat(share.toPlainString()).matches("\\d+\\.\\d{2}"));
    }

    @Test
    void remainderCentsGoToTheLargestContributor() {
        Map<UUID, Money> shares = SplitCalculator.allocate(Money.brl("100.00"),
                weights(A, "1.00", B, "1.00", C, "1.00"));

        // 33.33 + 33.33 + 33.33 = 99.99; o centavo que falta vai ao maior peso (empate: primeiro da ordem)
        assertThat(sum(shares)).isEqualTo(Money.brl("100.00"));
        assertThat(shares.get(A)).isEqualTo(Money.brl("33.34"));
        assertThat(shares.get(B)).isEqualTo(Money.brl("33.33"));
    }

    @Test
    void equalWeightsSplitEvenly() {
        Map<UUID, Money> shares = SplitCalculator.allocate(Money.brl("1000.00"), weights(A, "1.00", B, "1.00"));

        assertThat(shares.get(A)).isEqualTo(Money.brl("500.00"));
        assertThat(shares.get(B)).isEqualTo(Money.brl("500.00"));
    }

    @Test
    void singleMemberBearsTheWholeTarget() {
        assertThat(SplitCalculator.allocate(Money.brl("250.00"), weights(A, "1.00")).get(A))
                .isEqualTo(Money.brl("250.00"));
    }
}
