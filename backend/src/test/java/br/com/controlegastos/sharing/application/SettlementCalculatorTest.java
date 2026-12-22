package br.com.controlegastos.sharing.application;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Transferências mínimas do acerto (design.md, decisão 5). Contrato esperado:
 * {@code SettlementCalculator.transfers(Map<UUID, Money> balances)} devolve
 * {@code List<SettlementCalculator.Transfer(UUID from, UUID to, Money amount)>} (devedor, credor, valor),
 * pareando o maior devedor com o maior credor; no máximo n-1 transferências.
 */
class SettlementCalculatorTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private Map<UUID, Money> balances(Object... pairs) {
        Map<UUID, Money> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((UUID) pairs[i], Money.brl((String) pairs[i + 1]));
        return map;
    }

    @Test
    void twoMembersProduceOneTransfer() {
        List<SettlementCalculator.Transfer> transfers =
                SettlementCalculator.transfers(balances(A, "100.00", B, "-100.00"));

        assertThat(transfers).containsExactly(new SettlementCalculator.Transfer(B, A, Money.brl("100.00")));
    }

    @Test
    void threeMembersNeedAtMostTwoTransfersAndCreditorReceivesTheFullAmount() {
        List<SettlementCalculator.Transfer> transfers =
                SettlementCalculator.transfers(balances(A, "60.00", B, "-20.00", C, "-40.00"));

        assertThat(transfers).hasSizeLessThanOrEqualTo(2);
        Money received = transfers.stream().filter(t -> t.to().equals(A))
                .map(SettlementCalculator.Transfer::amount).reduce(Money.zero(), Money::add);
        assertThat(received).isEqualTo(Money.brl("60.00"));
        assertThat(transfers).noneMatch(t -> t.from().equals(A));
    }

    @Test
    void settledBalancesProduceNoTransfer() {
        assertThat(SettlementCalculator.transfers(balances(A, "0.00", B, "0.00"))).isEmpty();
    }

    @Test
    void pairsLargestDebtorWithLargestCreditor() {
        List<SettlementCalculator.Transfer> transfers =
                SettlementCalculator.transfers(balances(A, "50.00", B, "-50.00", C, "0.00"));

        assertThat(transfers).containsExactly(new SettlementCalculator.Transfer(B, A, Money.brl("50.00")));
    }
}
