package br.com.controlegastos.identity.application;

import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/** Ponto único de verificação premium (ADR-0043); hoje todas as contas passam. */
@NamedInterface
public interface PremiumAccess {

    boolean isAllowed(UUID userId);
}
