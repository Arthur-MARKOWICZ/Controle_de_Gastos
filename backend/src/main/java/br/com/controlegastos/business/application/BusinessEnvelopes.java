package br.com.controlegastos.business.application;

import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/** Porta implementada por quem guarda as verbas; o negócio não as conhece. */
@NamedInterface("ports")
public interface BusinessEnvelopes {

    boolean hasActive(UUID ownerId);

    /** As verbas ativas, inclusive as do negócio, cabem na renda do mês corrente. */
    boolean fitsCombined(UUID ownerId);
}
