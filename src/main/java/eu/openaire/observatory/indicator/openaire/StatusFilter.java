package eu.openaire.observatory.indicator.openaire;

import java.util.List;
import java.util.Objects;

/**
 * Which results a sub-query counts by status: those with any of {@code accessModes} (every result
 * when empty) and, when {@code licenseField} is not null, with that licence flag set.
 */
public record StatusFilter(List<OpenAireAccessMode> accessModes, String licenseField) {

    /** Every result, whatever its status. */
    public static final StatusFilter ANY = new StatusFilter(List.of(), null);

    public StatusFilter {
        accessModes = List.copyOf(Objects.requireNonNull(accessModes, "accessModes"));
    }

    public static StatusFilter of(OpenAireAccessMode accessMode) {
        return anyOf(List.of(accessMode));
    }

    public static StatusFilter anyOf(List<OpenAireAccessMode> accessModes) {
        return new StatusFilter(accessModes, null);
    }

    public static StatusFilter of(OpenAireOaLicenseStatus status) {
        return new StatusFilter(List.of(status.accessMode()), status.licenseField());
    }
}
