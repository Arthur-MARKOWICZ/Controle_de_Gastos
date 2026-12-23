package br.com.controlegastos.identity.web;

import br.com.controlegastos.identity.application.AgentPairingException;
import br.com.controlegastos.identity.application.AgentPairingService;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.identity.application.SessionService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Pareamento e gestão de agentes MCP (ADR-0040). */
@RestController
@RequestMapping("/api/v1/auth/agent")
public class AgentController {

    private final AgentPairingService pairings;
    private final SessionService sessions;
    private final AuthenticationService authentication;
    private final String cookieName;

    public AgentController(
            AgentPairingService pairings,
            SessionService sessions,
            AuthenticationService authentication,
            @Value("${app.auth.cookie-name}") String cookieName
    ) {
        this.pairings = pairings;
        this.sessions = sessions;
        this.authentication = authentication;
        this.cookieName = cookieName;
    }

    @PostMapping("/pairings")
    ResponseEntity<PairingStartResponse> start(
            @Valid @RequestBody PairingStartRequest request, HttpServletRequest httpRequest) {
        AgentPairingService.StartedPairing started = pairings.start(request.label(), httpRequest.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(new PairingStartResponse(
                started.userCode(), started.deviceSecret(), started.expiresIn(), started.interval()));
    }

    @PostMapping("/pairings/approve")
    ResponseEntity<Void> approve(@Valid @RequestBody PairingCodeRequest request, HttpServletRequest httpRequest) {
        requireNonAgentSession();
        pairings.approve(authentication.currentUserId(), request.userCode(), httpRequest.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/pairings/deny")
    ResponseEntity<Void> deny(@Valid @RequestBody PairingCodeRequest request, HttpServletRequest httpRequest) {
        requireNonAgentSession();
        pairings.deny(authentication.currentUserId(), request.userCode(), httpRequest.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/pairings/{userCode}")
    PairingRequestResponse inspect(@PathVariable String userCode, HttpServletRequest httpRequest) {
        requireNonAgentSession();
        AgentPairingService.PairingRequest found =
                pairings.inspect(authentication.currentUserId(), userCode, httpRequest.getRemoteAddr());
        return new PairingRequestResponse(found.label(), found.requestedAt(), found.expiresAt());
    }

    /** Antes de qualquer consulta ao pareamento, para o 403 não consumir tentativas nem alterá-lo. */
    private void requireNonAgentSession() {
        if (sessions.isAgentSession(authentication.currentSessionId())) {
            throw new AgentPairingException(AgentPairingException.Reason.FORBIDDEN);
        }
    }

    @PostMapping("/pairings/token")
    PairingTokenResponse redeem(@Valid @RequestBody PairingTokenRequest request) {
        SessionService.AuthenticatedSession session = pairings.redeem(request.deviceSecret());
        return new PairingTokenResponse(
                session.accessToken(), "Bearer", session.expiresIn(), session.refreshToken(), cookieName);
    }

    @GetMapping("/sessions")
    List<AgentSessionResponse> list() {
        return sessions.listAgentSessions(authentication.currentUserId()).stream()
                .map(session -> new AgentSessionResponse(
                        session.id(), session.label(), session.createdAt(), session.lastUsedAt(),
                        session.unconfirmedWrites()))
                .toList();
    }

    @DeleteMapping("/sessions/{id}")
    ResponseEntity<Void> revoke(@PathVariable UUID id) {
        return sessions.revokeAgentSession(authentication.currentUserId(), id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    @PutMapping("/sessions/{id}/unconfirmed-writes")
    @ApiResponse(responseCode = "204")
    ResponseEntity<Void> setUnconfirmedWrites(
            @PathVariable UUID id, @Valid @RequestBody UnconfirmedWritesRequest request) {
        requireNonAgentSession();
        return sessions.setUnconfirmedWrites(authentication.currentUserId(), id, request.allowed())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    @GetMapping("/sessions/current")
    CurrentAgentSessionResponse current() {
        return new CurrentAgentSessionResponse(sessions.unconfirmedWrites(authentication.currentSessionId()));
    }

    public record UnconfirmedWritesRequest(@NotNull Boolean allowed) { }

    public record CurrentAgentSessionResponse(boolean unconfirmedWrites) { }

    public record PairingStartRequest(@NotBlank @Size(max = 80) String label) { }

    public record PairingCodeRequest(@NotBlank @Size(max = 32) String userCode) { }

    public record PairingTokenRequest(@NotBlank @Size(max = 128) String deviceSecret) { }

    public record PairingStartResponse(String userCode, String deviceSecret, long expiresIn, long interval) { }

    public record PairingRequestResponse(String label, Instant requestedAt, Instant expiresAt) { }

    public record PairingTokenResponse(
            String accessToken, String tokenType, long expiresIn, String refreshToken, String refreshCookieName) { }

    public record AgentSessionResponse(
            UUID id, String label, Instant createdAt, Instant lastUsedAt, boolean unconfirmedWrites) { }
}
