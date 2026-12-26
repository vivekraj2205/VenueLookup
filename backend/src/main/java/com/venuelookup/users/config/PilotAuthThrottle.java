package com.venuelookup.users.config;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

/** Single-instance admission limit before JSON parsing or BCrypt. Global caps bound peer-map size.
 * Peer identity uses the transport address, never user-supplied forwarded headers. */
final class PilotAuthThrottle extends OncePerRequestFilter {
    private final Clock clock;
    private long window = Long.MIN_VALUE;
    private int total;
    private final Semaphore active = new Semaphore(4);
    private final Map<String, Integer> peers = new HashMap<>();

    PilotAuthThrottle(Clock clock) { this.clock = clock; }

    synchronized long retryAfter(String peer) {
        long seconds = Instant.now(clock).getEpochSecond();
        long current = Math.floorDiv(seconds, 60);
        if (current != window) {
            window = current;
            peers.clear();
            total = 0;
        }
        int count = peers.getOrDefault(peer, 0);
        if (total >= 60 || count >= 12) return 60 - Math.floorMod(seconds, 60);
        total++;
        peers.put(peer, count + 1);
        return 0;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return !"POST".equals(request.getMethod()) ||
                !(path.equals("/api/v1/auth/register") || path.equals("/api/v1/auth/login") || path.equals("/api/v1/auth/recover") || path.equals("/api/v1/auth/me/delete"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long retry = retryAfter(request.getRemoteAddr());
        if (retry == 0 && active.tryAcquire()) {
            try { chain.doFilter(request, response); } finally { active.release(); }
            return;
        }
        if (retry == 0) retry = 1;
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(retry));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/problem+json");
        response.getWriter().write("{\"title\":\"Too many authentication attempts\",\"status\":429,\"detail\":\"Wait before trying again.\"}");
    }
}
