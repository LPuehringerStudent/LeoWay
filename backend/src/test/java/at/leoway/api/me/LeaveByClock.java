package at.leoway.api.me;

import java.time.Clock;

/** Test-only access to the endpoint's clock, without exposing test controls in production. */
public final class LeaveByClock {
    private LeaveByClock() {}

    public static void set(LeaveByResource resource, Clock clock) {
        resource.useClock(clock);
    }
}
