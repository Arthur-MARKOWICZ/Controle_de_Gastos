package br.com.controlegastos;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModuleDependency;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTest {

    private static final ApplicationModules MODULES = ApplicationModules.of(ControleGastosApplication.class);

    @Test
    void moduleDependenciesRespectDeclaredBoundaries() {
        MODULES.verify();
    }

    /** ADR-0034 e ADR-0048: investimentos só conhece dinheiro e identidade; só relatórios o lê. */
    @Test
    void investmentsIsIsolatedFromTheBudget() {
        ApplicationModule investments = MODULES.getModuleByName("investments").orElseThrow();

        assertThat(dependencyNames(investments)).isSubsetOf("identity", "shared.money");
        List<String> dependents = MODULES.stream()
                .filter(module -> dependencyNames(module).contains("investments"))
                .map(module -> module.getIdentifier().toString())
                .toList();
        assertThat(dependents).containsExactly("reporting");
    }

    /** ADR-0049: o negócio não conhece verbas nem lançamentos; eles é que dependem dele. */
    @Test
    void businessDoesNotDependOnEnvelopesOrLedger() {
        ApplicationModule business = MODULES.getModuleByName("business").orElseThrow();

        assertThat(dependencyNames(business)).doesNotContain("envelopes", "ledger", "income");
    }

    private static Set<String> dependencyNames(ApplicationModule module) {
        return module.getDirectDependencies(MODULES).stream()
                .map(ApplicationModuleDependency::getTargetModule)
                .map(target -> target.getIdentifier().toString())
                .collect(Collectors.toSet());
    }
}
