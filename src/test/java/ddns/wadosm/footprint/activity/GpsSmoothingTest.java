package ddns.wadosm.footprint.activity;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GpsSmoothingTest {

    private static final double LATITUDE = 50.0;
    private static final double LONGITUDE = 19.9;
    private static final double METERS_PER_DEGREE = 111_195;
    private static final double WALKING_SPEED = 1.4;
    private static final double GPS_JITTER_METERS = 4;
    private static final double INDOOR_WANDER_METERS = 20;
    private static final double SHARE_TOLERANCE = 0.03;
    private static final long SEED = 42;
    private static final int STANDING_EDGE_SECONDS = 10;

    private final Random random = new Random(SEED);

    @Test
    void jitter_while_standing_adds_no_distance() {
        Track track = new Track();
        track.stand(120, GPS_JITTER_METERS);

        GpsSmoothing.Smoothed smoothed = GpsSmoothing.smooth(track.route(), WALKING_SPEED).orElseThrow();

        // A few edge points may still count as moving; the jitter itself is gone
        assertThat(smoothed.meters()).isLessThan(GPS_JITTER_METERS);
        assertThat(smoothed.movingSeconds()).isLessThan(STANDING_EDGE_SECONDS);
    }

    @Test
    void a_zigzag_along_a_straight_walk_is_straightened() {
        Track track = new Track();
        track.walk(600, 0, GPS_JITTER_METERS);
        double walked = 599 * WALKING_SPEED;
        assertThat(track.route().distance().getLast()).isGreaterThan(walked * 2);

        GpsSmoothing.Smoothed smoothed = GpsSmoothing.smooth(track.route(), WALKING_SPEED).orElseThrow();

        assertThat(smoothed.meters()).isCloseTo(walked, within(walked * SHARE_TOLERANCE));
        assertThat(smoothed.movingSeconds()).isEqualTo(599);
    }

    @Test
    void a_corner_is_kept() {
        Track track = new Track();
        track.walk(300, 0, GPS_JITTER_METERS);
        track.walk(300, Math.PI / 2, GPS_JITTER_METERS);
        double walked = 599 * WALKING_SPEED;

        GpsSmoothing.Smoothed smoothed = GpsSmoothing.smooth(track.route(), WALKING_SPEED).orElseThrow();

        assertThat(smoothed.meters()).isCloseTo(walked, within(walked * SHARE_TOLERANCE));
    }

    @Test
    void a_phone_left_indoors_stands_still_while_its_gps_wanders() {
        Track track = new Track();
        track.walk(300, 0, GPS_JITTER_METERS);
        track.stand(1800, INDOOR_WANDER_METERS);
        track.walk(300, Math.PI, GPS_JITTER_METERS);
        double walked = 600 * WALKING_SPEED;

        GpsSmoothing.Smoothed smoothed = GpsSmoothing.smooth(track.route(), WALKING_SPEED).orElseThrow();

        assertThat(smoothed.meters()).isCloseTo(walked, within(walked * SHARE_TOLERANCE * 2));
        assertThat(smoothed.movingSeconds()).isBetween(550, 800);
    }

    @Test
    void every_point_keeps_its_time() {
        Track track = new Track();
        track.walk(100, 0, GPS_JITTER_METERS);
        Route route = track.route();

        Route smoothed = GpsSmoothing.smooth(route, WALKING_SPEED).orElseThrow().route();

        assertThat(smoothed.time()).isEqualTo(route.time());
        assertThat(smoothed.latitude()).hasSameSizeAs(route.latitude());
    }

    // One point a second; positions in metres east (x) and north (y) of the start
    private final class Track {
        private final List<Double> x = new ArrayList<>();
        private final List<Double> y = new ArrayList<>();
        private double trueX;
        private double trueY;

        void walk(int seconds, double heading, double jitter) {
            for (int second = 0; second < seconds; second++) {
                if (!x.isEmpty()) {
                    trueX += WALKING_SPEED * Math.sin(heading);
                    trueY += WALKING_SPEED * Math.cos(heading);
                }
                add(jitter);
            }
        }

        void stand(int seconds, double wander) {
            for (int second = 0; second < seconds; second++) {
                add(wander);
            }
        }

        private void add(double noise) {
            x.add(trueX + random.nextGaussian() * noise);
            y.add(trueY + random.nextGaussian() * noise);
        }

        Route route() {
            int points = x.size();
            double scaleX = METERS_PER_DEGREE * Math.cos(Math.toRadians(LATITUDE));
            List<Double> latitude = y.stream().map(north -> LATITUDE + north / METERS_PER_DEGREE).toList();
            List<Double> longitude = x.stream().map(east -> LONGITUDE + east / scaleX).toList();
            List<Integer> time = new ArrayList<>();
            List<Double> distance = new ArrayList<>();
            for (int index = 0; index < points; index++) {
                time.add(index);
                distance.add(index == 0 ? 0 : distance.getLast() + Haversine.meters(latitude.get(index - 1), longitude.get(index - 1),
                        latitude.get(index), longitude.get(index)));
            }
            return new Route(1, latitude, longitude, Collections.nCopies(points, false), time, distance, List.of(), List.of(), List.of());
        }
    }
}
