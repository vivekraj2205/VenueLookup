package com.venuelookup.users.config;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class PilotRequestGuardTest {
    static class MutableClock extends Clock {
        Instant now = Instant.ofEpochSecond(10);
        public ZoneId getZone(){ return ZoneOffset.UTC; }
        public Clock withZone(ZoneId z){ return this; }
        public Instant instant(){ return now; }
    }
    private MockHttpServletRequest request(String method, String route) {
        var request = new MockHttpServletRequest(method, route);
        request.setServletPath(route);
        request.setProtocol("HTTP/1.1");
        return request;
    }
    private int status(MockHttpServletRequest req) throws Exception {
        var response = new MockHttpServletResponse();
        var invoked = new AtomicInteger();
        new PilotRequestGuard(new MutableClock()).doFilter(req, response, (r,s) -> invoked.incrementAndGet());
        assertEquals(response.getStatus() == 200 ? 1 : 0, invoked.get());
        return response.getStatus();
    }
    @Test void boundsRateByPeerAndGlobally() {
        var clock = new MutableClock();
        var guard = new PilotRequestGuard(clock);
        for (int i=0;i<180;i++) assertEquals(0,guard.retryAfter("peer"));
        assertEquals(50,guard.retryAfter("peer"));
        for (int i=0;i<420;i++) assertEquals(0,guard.retryAfter("peer-"+i));
        assertEquals(50,guard.retryAfter("new-peer"));
        clock.now=Instant.ofEpochSecond(60);
        assertEquals(0,guard.retryAfter("peer"));
    }
    @Test void rejectsOversizedAndCompressedBodiesBeforeApplication() throws Exception {
        var r=request("POST","/api/v1/auth/login");
        r.setContent(new byte[65537]); assertEquals(413,status(r));
        r=request("POST","/api/v1/auth/login");
        r.addHeader("Content-Encoding","gzip"); assertEquals(415,status(r));
    }
    @Test void rejectsUnknownBodyAndExcessiveQuery() throws Exception {
        var r=request("PUT","/api/v1/enquiry-draft");
        r.addHeader("Transfer-Encoding","chunked"); assertEquals(411,status(r));
        r=request("GET","/api/v1/venues");
        r.setQueryString("x".repeat(4097)); assertEquals(414,status(r));
    }
    @Test void multipartOnlyForActualUploadRoute() throws Exception {
        var r=request("POST","/api/v1/auth/login");
        r.setContentType("multipart/form-data; boundary=test"); assertEquals(415,status(r));
        r=request("POST","/api/v1/owner/venues/11111111-1111-1111-1111-111111111111/images");
        r.setContentType("multipart/form-data; boundary=test"); r.setContent(new byte[65537]);
        assertEquals(200,status(r));
        r.setContent(new byte[6*1024*1024+1]); assertEquals(413,status(r));
    }
    @Test void uploadConcurrencyPermitReleasedEvenWhenChainThrows() throws Exception {
        var guard=new PilotRequestGuard(new MutableClock());
        var r=request("POST","/api/v1/owner/venues/11111111-1111-1111-1111-111111111111/images");
        assertThrows(jakarta.servlet.ServletException.class, () ->
            guard.doFilter(r,new MockHttpServletResponse(),(req,resp)->{
                var next=request("POST","/api/v1/owner/venues/11111111-1111-1111-1111-111111111111/images");
                var denied=new MockHttpServletResponse();
                guard.doFilter(next,denied,(a,b)->fail("second upload admitted"));
                assertEquals(429,denied.getStatus());
                throw new jakarta.servlet.ServletException("synthetic error");
            }));
        var after=new MockHttpServletResponse();
        guard.doFilter(request("POST","/api/v1/owner/venues/11111111-1111-1111-1111-111111111111/images"),
            after,(a,b)->{});
        assertEquals(200,after.getStatus());
    }
}
