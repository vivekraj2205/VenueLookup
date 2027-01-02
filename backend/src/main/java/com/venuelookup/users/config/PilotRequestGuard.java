package com.venuelookup.users.config;

import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Semaphore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

/** Bounded local admission for a small single-instance pilot, not a replacement for an edge proxy. */
final class PilotRequestGuard extends OncePerRequestFilter {
    static final long JSON_LIMIT = 64 * 1024;
    static final long MULTIPART_LIMIT = 6 * 1024 * 1024;
    private final Clock clock;
    private long window = Long.MIN_VALUE;
    private int total;
    private final Map<String, Integer> peers = new HashMap<>();
    private final Semaphore active = new Semaphore(12);
    private final Semaphore reads = new Semaphore(3);
    private final Semaphore uploads = new Semaphore(1);

    PilotRequestGuard(Clock clock) { this.clock = clock; }

    synchronized long retryAfter(String peer) {
        long seconds = clock.instant().getEpochSecond();
        long current = Math.floorDiv(seconds, 60);
        if (current != window) { window = current; peers.clear(); total = 0; }
        int count = peers.getOrDefault(peer, 0);
        if (total >= 600 || count >= 180) return 60 - Math.floorMod(seconds, 60);
        total++;
        peers.put(peer, count + 1);
        return 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long retry = retryAfter(request.getRemoteAddr());
        if (retry > 0) { reject(response, 429, "Request rate exceeded", retry); return; }
        String path = request.getServletPath();
        String method = request.getMethod();
        boolean upload = "POST".equals(method) && path.matches("/api/v1/owner/venues/[0-9a-fA-F-]{36}/images");
        boolean image = path.startsWith("/api/v1/images/");
        String query = request.getQueryString();
        if (query != null && query.length() > 4096) { reject(response, 414, "Query too long", 0); return; }
        String encoding = request.getHeader("Content-Encoding");
        if (encoding != null && !"identity".equalsIgnoreCase(encoding)) {
            reject(response, 415, "Compressed request bodies are not supported", 0); return;
        }
        // Explicit length is required for a body; do not parse unknown-size or chunked uploads.
        // HTTP/1.x without a framing header has no request body (e.g. POST approve).
        long length = request.getContentLengthLong();
        if (request.getHeader("Transfer-Encoding") != null ||
                (length < 0 && !request.getProtocol().startsWith("HTTP/1.") &&
                ("POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method)))) {
            reject(response, 411, "A bounded Content-Length is required", 0); return;
        }
        if (length > (upload ? MULTIPART_LIMIT : JSON_LIMIT)) {
            reject(response, 413, "Request body too large", 0); return;
        }
        String type = request.getContentType();
        if (!upload && type != null && type.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            reject(response, 415, "Multipart is only accepted by the image upload endpoint", 0); return;
        }
        if (!active.tryAcquire()) { reject(response, 429, "Server busy", 1); return; }
        Semaphore specialized = upload ? uploads : image ? reads : null;
        boolean admitted = specialized == null || specialized.tryAcquire();
        try {
            if (!admitted) { reject(response, 429, "Image service busy", 1); return; }
            chain.doFilter(request, response);
        } finally {
            if (admitted && specialized != null) specialized.release();
            active.release();
        }
    }

    private void reject(HttpServletResponse response, int status, String title, long retry) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setHeader("Cache-Control", "no-store");
        if (retry > 0) response.setHeader("Retry-After", Long.toString(retry));
        response.getWriter().write("{\"title\":\"" + title + "\",\"status\":" + status + "}");
    }
}
