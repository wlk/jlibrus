package io.github.wlk.jlibrus.mock;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Server-side sessions of the mock, with knobs tests use to simulate expiry. */
public final class MockState {

    /** Real Librus tokens slide with a 10 minute max age. */
    public static final Duration TOKEN_TTL = Duration.ofMinutes(10);

    private record Token(String login, Instant expiresAt) {
        boolean validAt(Instant now) {
            return expiresAt.isAfter(now);
        }
    }

    private final Clock clock;
    private final Map<String, MockAccount> accounts = new ConcurrentHashMap<>();
    private final Map<String, String> pendingLogins = new ConcurrentHashMap<>();
    private final IdRegistry codes = new IdRegistry();
    private final IdRegistry synergiaSessions = new IdRegistry();
    private final Map<String, Token> tokens = new ConcurrentHashMap<>();
    private final IdRegistry messageSessions = new IdRegistry();
    private final Map<String, Set<String>> readMessages = new ConcurrentHashMap<>();
    private final List<SentRecord> sent = new CopyOnWriteArrayList<>();
    private final AtomicLong lastSentId = new AtomicLong(900_000L);
    private final AtomicInteger passwordLogins = new AtomicInteger();
    private volatile boolean outage;
    private volatile boolean sendsFailAfterStoring;
    private final Set<String> switchedOff = ConcurrentHashMap.newKeySet();

    /** A message accepted by the mock's send endpoint. */
    public record SentRecord(String login, long id, List<String> recipients, String topic, String text,
                             String replyTo, Instant at) {
    }

    public MockState(Clock clock, List<MockAccount> accounts) {
        this.clock = clock;
        accounts.forEach(a -> this.accounts.put(a.login(), a));
    }

    /** Wall-clock time at the school (Librus shows local times). */
    LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), MockLibrus.ZONE);
    }

    LocalDate today() {
        return now().toLocalDate();
    }

    public Optional<MockAccount> account(String login) {
        return Optional.ofNullable(accounts.get(login));
    }

    String newApiSession() {
        String id = IdRegistry.randomId();
        pendingLogins.put(id, "");
        return id;
    }

    boolean knowsApiSession(String id) {
        return pendingLogins.containsKey(id);
    }

    void authenticate(String apiSession, String login) {
        pendingLogins.put(apiSession, login);
        passwordLogins.incrementAndGet();
    }

    Optional<String> authenticatedLogin(String apiSession) {
        return Optional.ofNullable(pendingLogins.get(apiSession)).filter(s -> !s.isEmpty());
    }

    String issueCode(String login) {
        return codes.issue(login);
    }

    Optional<String> redeemCode(String code) {
        return codes.take(code);
    }

    String newSynergiaSession(String login) {
        return synergiaSessions.issue(login);
    }

    Optional<String> synergiaLogin(String sessionId) {
        return synergiaSessions.find(sessionId);
    }

    String newToken(String login) {
        String token = IdRegistry.randomId();
        tokens.put(token, new Token(login, clock.instant().plus(TOKEN_TTL)));
        return token;
    }

    /**
     * Login of a valid token; using a token slides its expiry like Librus does. The slide is one atomic step, so
     * a concurrent {@link #expireTokens()} cannot be undone by it.
     */
    Optional<String> tokenLogin(String token) {
        Instant now = clock.instant();
        Token used = tokens.computeIfPresent(token,
                (key, found) -> found.validAt(now) ? new Token(found.login(), now.plus(TOKEN_TTL)) : found);
        return Optional.ofNullable(used).filter(t -> t.validAt(now)).map(Token::login);
    }

    String newMessageSession(String login) {
        return messageSessions.issue(login);
    }

    Optional<String> messageLogin(String sessionId) {
        return messageSessions.find(sessionId);
    }

    void markRead(String login, String messageId) {
        readMessages.computeIfAbsent(login, k -> ConcurrentHashMap.newKeySet()).add(messageId);
    }

    boolean isRead(String login, String messageId) {
        return readMessages.getOrDefault(login, Set.of()).contains(messageId);
    }

    long recordSent(String login, List<String> recipients, String topic, String text, String replyTo) {
        long id = lastSentId.incrementAndGet();
        sent.add(new SentRecord(login, id, List.copyOf(recipients), topic, text, replyTo, clock.instant()));
        return id;
    }

    public List<SentRecord> sentMessages() {
        return List.copyOf(sent);
    }

    public int passwordLogins() {
        return passwordLogins.get();
    }

    /** While on, every endpoint answers 503 "Przerwa techniczna" (maintenance). */
    public void setOutage(boolean on) {
        outage = on;
    }

    public boolean outage() {
        return outage;
    }

    /**
     * While on, a message that is sent is stored in the outbox and still answered 502, as when Librus keeps a message
     * but its gateway fails before answering.
     */
    public void failSendsAfterStoring(boolean on) {
        sendsFailAfterStoring = on;
    }

    boolean sendsFailAfterStoring() {
        return sendsFailAfterStoring;
    }

    /** Simulates a school that switched these API resources off: they answer 403 "AccessDeny". */
    public void switchOff(String... resources) {
        switchedOff.addAll(List.of(resources));
    }

    public void switchOnEverything() {
        switchedOff.clear();
    }

    public boolean switchedOff(String resource) {
        return switchedOff.contains(resource);
    }

    /** Simulates idle expiry of every API token (Synergia session cookies stay valid). */
    public void expireTokens() {
        tokens.clear();
    }

    /** Simulates the whole Synergia session being gone (tokens and session ids). */
    public void expireSynergiaSessions() {
        tokens.clear();
        synergiaSessions.clear();
    }

    /** Simulates the messages module dropping its own session. */
    public void expireMessageSessions() {
        messageSessions.clear();
    }
}
