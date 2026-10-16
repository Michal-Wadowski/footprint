package ddns.wadosm.footprint.sync;

import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;
import java.util.Optional;

/**
 * Persistent sync status, so a restart does not forget a block or an expired session.
 *
 * @param sessionExpired scheduled sync waits for a new session to be pasted
 */
@Serdeable
public record SyncState(Optional<Instant> lastRunAt,
                        Optional<Instant> lastSuccessAt,
                        Optional<SyncResult> lastResult,
                        Optional<SyncError> lastError,
                        Optional<Instant> nextRunAt,
                        boolean sessionExpired,
                        Optional<Block> block,
                        int consecutiveNetworkFailures) {

    public static SyncState initial() {
        return new SyncState(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false,
                Optional.empty(), 0);
    }

    public SyncState succeeded(Instant at, SyncResult result) {
        return new SyncState(Optional.of(at), Optional.of(at), Optional.of(result), Optional.empty(), nextRunAt, false, block, 0);
    }

    public SyncState failed(Instant at, SyncError error, boolean expired, Optional<Block> newBlock, int networkFailures) {
        return new SyncState(Optional.of(at), lastSuccessAt, lastResult, Optional.of(error), nextRunAt, expired, newBlock, networkFailures);
    }

    public SyncState scheduledAt(Instant at) {
        return new SyncState(lastRunAt, lastSuccessAt, lastResult, lastError, Optional.of(at), sessionExpired, block,
                consecutiveNetworkFailures);
    }

    public SyncState withoutNextRun() {
        return new SyncState(lastRunAt, lastSuccessAt, lastResult, lastError, Optional.empty(), sessionExpired, block,
                consecutiveNetworkFailures);
    }

    public SyncState withNewSession() {
        return new SyncState(lastRunAt, lastSuccessAt, lastResult, lastError, nextRunAt, false, block, consecutiveNetworkFailures);
    }

    public SyncState unblocked() {
        return new SyncState(lastRunAt, lastSuccessAt, lastResult, lastError, nextRunAt, sessionExpired, Optional.empty(),
                consecutiveNetworkFailures);
    }
}
