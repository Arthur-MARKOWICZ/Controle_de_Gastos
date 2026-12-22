package br.com.controlegastos.sharing.application;

import br.com.controlegastos.shared.money.Money;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Transferências mínimas: pareia o maior devedor com o maior credor, no máximo n-1 transferências. */
public final class SettlementCalculator {

    private SettlementCalculator() {
    }

    public record Transfer(UUID from, UUID to, Money amount) {
    }

    /** {@code balances}: saldo líquido por pessoa (positivo = credor). Soma esperada zero. */
    public static List<Transfer> transfers(Map<UUID, Money> balances) {
        List<Map.Entry<UUID, Money>> debtors = new ArrayList<>();
        List<Map.Entry<UUID, Money>> creditors = new ArrayList<>();
        balances.forEach((id, balance) -> {
            if (balance.isNegative()) debtors.add(Map.entry(id, Money.zero().subtract(balance)));
            else if (!balance.equals(Money.zero())) creditors.add(Map.entry(id, balance));
        });
        List<Transfer> transfers = new ArrayList<>();
        // listas mutáveis de [id, restante]; max estável preserva a ordem de inserção nos empates
        List<UUID> debtorIds = new ArrayList<>(debtors.stream().map(Map.Entry::getKey).toList());
        List<Money> debtorLeft = new ArrayList<>(debtors.stream().map(Map.Entry::getValue).toList());
        List<UUID> creditorIds = new ArrayList<>(creditors.stream().map(Map.Entry::getKey).toList());
        List<Money> creditorLeft = new ArrayList<>(creditors.stream().map(Map.Entry::getValue).toList());
        while (!debtorIds.isEmpty() && !creditorIds.isEmpty()) {
            int d = indexOfMax(debtorLeft);
            int c = indexOfMax(creditorLeft);
            Money amount = debtorLeft.get(d).compareTo(creditorLeft.get(c)) <= 0 ? debtorLeft.get(d) : creditorLeft.get(c);
            transfers.add(new Transfer(debtorIds.get(d), creditorIds.get(c), amount));
            debtorLeft.set(d, debtorLeft.get(d).subtract(amount));
            creditorLeft.set(c, creditorLeft.get(c).subtract(amount));
            if (debtorLeft.get(d).equals(Money.zero())) { debtorIds.remove(d); debtorLeft.remove(d); }
            if (creditorLeft.get(c).equals(Money.zero())) { creditorIds.remove(c); creditorLeft.remove(c); }
        }
        return transfers;
    }

    private static int indexOfMax(List<Money> values) {
        int best = 0;
        for (int i = 1; i < values.size(); i++) {
            if (values.get(i).compareTo(values.get(best)) > 0) best = i;
        }
        return best;
    }
}
