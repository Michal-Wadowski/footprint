package ddns.wadosm.footprint.export;

import ddns.wadosm.footprint.activity.GpxTrack;
import ddns.wadosm.footprint.strava.SchemaMismatchException;
import jakarta.inject.Singleton;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.StringReader;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Streams the track points of a Strava GPX (GPX 1.1 with Garmin TrackPointExtension: hr, cad). Track points must have
 * lat/lon; elevation, time, heart rate and cadence are kept only when every point has them, so all series stay
 * aligned.
 */
@Singleton
public class GpxParser {

    private static final String TRACK_POINT = "trkpt";
    private static final String LATITUDE = "lat";
    private static final String LONGITUDE = "lon";
    private static final String ELEVATION = "ele";
    private static final String TIME = "time";
    private static final String HEART_RATE = "hr";
    private static final String CADENCE = "cad";
    private static final String TRACK_POINT_EXTENSION_NS = "http://www.garmin.com/xmlschemas/TrackPointExtension/v1";

    private final XMLInputFactory factory = secureFactory();

    public GpxTrack parse(String name, String gpx) {
        List<Double> latitude = new ArrayList<>();
        List<Double> longitude = new ArrayList<>();
        List<Optional<Double>> elevation = new ArrayList<>();
        List<Optional<Instant>> time = new ArrayList<>();
        List<Optional<Integer>> heartRate = new ArrayList<>();
        List<Optional<Integer>> cadence = new ArrayList<>();
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(gpx));
            boolean inPoint = false;
            while (reader.hasNext()) {
                if (reader.next() != XMLStreamConstants.START_ELEMENT) {
                    if (reader.getEventType() == XMLStreamConstants.END_ELEMENT && TRACK_POINT.equals(reader.getLocalName())) {
                        inPoint = false;
                    }
                    continue;
                }
                String element = reader.getLocalName();
                if (TRACK_POINT.equals(element)) {
                    inPoint = true;
                    latitude.add(Double.parseDouble(reader.getAttributeValue(null, LATITUDE)));
                    longitude.add(Double.parseDouble(reader.getAttributeValue(null, LONGITUDE)));
                    elevation.add(Optional.empty());
                    time.add(Optional.empty());
                    heartRate.add(Optional.empty());
                    cadence.add(Optional.empty());
                } else if (inPoint && ELEVATION.equals(element)) {
                    elevation.set(elevation.size() - 1, Optional.of(Double.parseDouble(reader.getElementText().strip())));
                } else if (inPoint && TIME.equals(element)) {
                    time.set(time.size() - 1, Optional.of(Instant.parse(reader.getElementText().strip())));
                } else if (inPoint && HEART_RATE.equals(element) && TRACK_POINT_EXTENSION_NS.equals(reader.getNamespaceURI())) {
                    heartRate.set(heartRate.size() - 1, Optional.of((int) Math.round(Double.parseDouble(reader.getElementText().strip()))));
                } else if (inPoint && CADENCE.equals(element) && TRACK_POINT_EXTENSION_NS.equals(reader.getNamespaceURI())) {
                    cadence.set(cadence.size() - 1, Optional.of((int) Math.round(Double.parseDouble(reader.getElementText().strip()))));
                }
            }
        } catch (XMLStreamException | NumberFormatException | NullPointerException | DateTimeParseException e) {
            throw new SchemaMismatchException(name, "unreadable GPX (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
        }
        return new GpxTrack(latitude, longitude, complete(elevation), complete(time), complete(heartRate), complete(cadence));
    }

    private static <T> List<T> complete(List<Optional<T>> values) {
        return values.stream().allMatch(Optional::isPresent) ? values.stream().map(Optional::orElseThrow).toList() : List.of();
    }

    // Export files are data, not trusted XML: no DTDs, no external entities
    private static XMLInputFactory secureFactory() {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        return factory;
    }
}
