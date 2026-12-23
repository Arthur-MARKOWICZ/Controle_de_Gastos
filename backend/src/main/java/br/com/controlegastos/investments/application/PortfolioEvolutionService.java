package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.PortfolioSnapshot;
import br.com.controlegastos.investments.infrastructure.PortfolioSnapshotRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/** Histórico mensal do titular autenticado, só o que o job gravou. */
@Service
public class PortfolioEvolutionService {

    private final PortfolioSnapshotRepository snapshots;
    private final AuthenticationService authentication;
    private final NetAccess access;

    public PortfolioEvolutionService(PortfolioSnapshotRepository snapshots, AuthenticationService authentication,
                                     NetAccess access) {
        this.snapshots = snapshots;
        this.authentication = authentication;
        this.access = access;
    }

    public List<PortfolioSnapshot> history() {
        access.require();
        return snapshots.findHistory(authentication.currentUserId());
    }
}
