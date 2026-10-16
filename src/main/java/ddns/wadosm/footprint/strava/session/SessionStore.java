package ddns.wadosm.footprint.strava.session;

import java.util.Optional;

public interface SessionStore {

    Optional<StravaSession> load();

    void save(StravaSession session);
}
