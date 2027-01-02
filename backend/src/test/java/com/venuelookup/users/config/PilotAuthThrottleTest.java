package com.venuelookup.users.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PilotAuthThrottleTest {
    @Test void limitsPeerAndAllPeersAndResetsWithoutRetention() {
        class MutableClock extends Clock {
            Instant now=Instant.ofEpochSecond(10);
            public ZoneId getZone(){return ZoneOffset.UTC;}
            public Clock withZone(ZoneId zone){return this;}
            public Instant instant(){return now;}
        }
        var clock = new MutableClock();
        var throttle = new PilotAuthThrottle(clock);
        for (int i=0;i<12;i++) assertEquals(0,throttle.retryAfter("peer"));
        assertEquals(50,throttle.retryAfter("peer"));
        for (int i=0;i<48;i++) assertEquals(0,throttle.retryAfter("peer-"+i));
        assertEquals(50,throttle.retryAfter("new-peer"));
        clock.now=Instant.ofEpochSecond(60);
        assertEquals(0,throttle.retryAfter("peer"));
        assertEquals(0,throttle.retryAfter("new-peer"));
    }
}
