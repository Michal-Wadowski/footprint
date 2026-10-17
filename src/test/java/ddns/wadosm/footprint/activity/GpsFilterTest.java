package ddns.wadosm.footprint.activity;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GpsFilterTest {

    private static final double START_LATITUDE = 50.0;
    private static final double LONGITUDE = 19.9;
    private static final double METERS_PER_DEGREE = 111_195;
    private static final double WALKING_SPEED = 1.4;
    private static final double WALKING_STEP_DEGREES = WALKING_SPEED / METERS_PER_DEGREE;
    private static final double TOLERANCE_METERS = 1;
    private static final double UNKNOWN_SPEED = 0;
    private static final double RUNNING_SPEED = 3;

    @Test
    void a_clean_walk_is_left_as_it_is() {
        Route walk = walk(new Track(), 300).route();

        GpsFilter.Filtered filtered = GpsFilter.filter(walk, "Walk", WALKING_SPEED);

        assertThat(filtered.route()).isSameAs(walk);
        assertThat(filtered.removedPoints()).isZero();
    }

    @Test
    void a_single_teleport_is_removed_with_its_distance() {
        Track track = walk(new Track(), 100);
        double resumeAt = track.lastLatitude();
        track.add(resumeAt + 500 / METERS_PER_DEGREE);
        track.add(resumeAt);
        walk(track, 99);

        GpsFilter.Filtered filtered = GpsFilter.filter(track.route(), "Walk", WALKING_SPEED);

        assertThat(filtered.removedPoints()).isEqualTo(1);
        assertThat(filtered.route().latitude()).hasSize(200);
        assertThat(filtered.route().time()).doesNotContain(100);
        assertThat(filtered.route().distance().getLast()).isCloseTo(198 * WALKING_SPEED, within(TOLERANCE_METERS));
    }

    @Test
    void a_steady_drift_too_fast_for_a_walk_that_jumps_back_is_removed() {
        double driftStep = 11.6 / METERS_PER_DEGREE;
        Track track = walk(new Track(), 200);
        double resumeAt = track.lastLatitude();
        for (int second = 0; second < 40; second++) {
            track.add(track.lastLatitude() + driftStep);
        }
        track.add(resumeAt);
        walk(track, 200);

        assertThat(GpsFilter.filter(track.route(), "Walk", WALKING_SPEED).removedPoints()).isEqualTo(40);
    }

    @Test
    void a_phone_running_on_while_the_runner_waits_at_a_crossing_is_removed() {
        Track track = new Track();
        for (int second = 0; second < 300; second++) {
            track.add(START_LATITUDE + second * RUNNING_SPEED / METERS_PER_DEGREE);
        }
        double crossing = track.lastLatitude();
        for (int second = 1; second <= 22; second++) {
            track.add(crossing + second * 3.5 / METERS_PER_DEGREE);
        }
        for (int second = 0; second < 10; second++) {
            track.add(crossing);
        }
        for (int second = 1; second <= 100; second++) {
            track.add(crossing - second * RUNNING_SPEED / METERS_PER_DEGREE);
        }

        // Within the 8 m/s a runner can reach, but twice this runner's pace
        assertThat(GpsFilter.filter(track.route(), "Run", RUNNING_SPEED).removedPoints()).isEqualTo(22);
    }

    @Test
    void the_same_speed_is_fine_for_a_ride() {
        double rideStep = 11.6 / METERS_PER_DEGREE;
        Track track = new Track();
        for (int second = 0; second < 300; second++) {
            track.add(START_LATITUDE + second * rideStep);
        }

        assertThat(GpsFilter.filter(track.route(), "Ride", UNKNOWN_SPEED).removedPoints()).isZero();
    }

    @Test
    void a_relocation_during_a_long_pause_is_kept() {
        Track track = walk(new Track(), 100);
        track.pause(600);
        track.add(track.lastLatitude() + 5000 / METERS_PER_DEGREE);
        walk(track, 100);

        assertThat(GpsFilter.filter(track.route(), "Walk", WALKING_SPEED).removedPoints()).isZero();
    }

    @Test
    void a_long_stretch_in_a_vehicle_after_the_walk_is_removed() {
        Track track = walk(new Track(), 1000);
        for (int second = 0; second < 75; second++) {
            track.add(track.lastLatitude() + 23 / METERS_PER_DEGREE);
        }

        GpsFilter.Filtered filtered = GpsFilter.filter(track.route(), "Walk", WALKING_SPEED);

        assertThat(filtered.removedPoints()).isEqualTo(75);
        assertThat(filtered.route().distance().getLast()).isCloseTo(999 * WALKING_SPEED, within(TOLERANCE_METERS));
    }

    private static Track walk(Track track, int seconds) {
        double from = track.latitude.isEmpty() ? START_LATITUDE : track.lastLatitude() + WALKING_STEP_DEGREES;
        for (int second = 0; second < seconds; second++) {
            track.add(from + second * WALKING_STEP_DEGREES);
        }
        return track;
    }

    // A track going north along one meridian, one point a second
    private static final class Track {
        private final List<Double> latitude = new ArrayList<>();
        private final List<Integer> time = new ArrayList<>();
        private int nextSecond;

        void add(double pointLatitude) {
            latitude.add(pointLatitude);
            time.add(nextSecond++);
        }

        void pause(int seconds) {
            nextSecond += seconds;
        }

        double lastLatitude() {
            return latitude.getLast();
        }

        Route route() {
            List<Double> distance = new ArrayList<>();
            for (int index = 0; index < latitude.size(); index++) {
                distance.add(index == 0 ? 0 : distance.getLast() + Haversine.meters(latitude.get(index - 1), LONGITUDE, latitude.get(index), LONGITUDE));
            }
            int points = latitude.size();
            return new Route(1, List.copyOf(latitude), Collections.nCopies(points, LONGITUDE), Collections.nCopies(points, false),
                    List.copyOf(time), distance, List.of(), List.of(), List.of());
        }
    }
}
