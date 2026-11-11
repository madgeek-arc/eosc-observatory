package eu.openaire.observatory.indicator.dimension;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One selectable value of a dimension: the {@code code} a query filters or groups by, and its
 * display {@code label}.
 *
 * <p>{@code group} optionally places the member in a category within its dimension. Members with
 * the same {@code group} share a meaning a client can act on without knowing individual codes: it
 * can section a member picker by group (telling apart members whose labels repeat across groups),
 * or choose how to word a result series by the group of the member that series is filtered or
 * grouped by. A group's code is stable and machine-readable, not a display string; which group
 * codes exist, and what each means, is defined per dimension. {@code null} — and omitted from the
 * wire — for a dimension that does not group its members.
 */
public record DimensionMember(String code, String label, @JsonInclude(JsonInclude.Include.NON_NULL) String group) {

    /** An ungrouped member. */
    public DimensionMember(String code, String label) {
        this(code, label, null);
    }
}
