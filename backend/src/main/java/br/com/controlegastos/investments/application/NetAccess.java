package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.identity.application.PremiumRequiredException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/** Acesso premium do titular autenticado e a data de referência das estimativas líquidas. */
@Component
public class NetAccess {

    private final PremiumAccess premium;
    private final AuthenticationService authentication;
    private final Clock clock;

    public NetAccess(PremiumAccess premium, AuthenticationService authentication, Clock clock) {
        this.premium = premium;
        this.authentication = authentication;
        this.clock = clock;
    }

    public boolean allowed() {
        return premium.isAllowed(authentication.currentUserId());
    }

    public void require() {
        if (!allowed()) throw new PremiumRequiredException();
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
    }
}
