package ddns.wadosm.footprint.settings;

import lombok.Getter;

import java.util.List;

@Getter
public class InvalidSettingsException extends RuntimeException {

    private final List<String> problems;

    public InvalidSettingsException(List<String> problems) {
        super(String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }
}
