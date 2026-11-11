package eu.openaire.observatory.indicator.model;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Storage-agnostic on purpose: whatever persistence is chosen later (registry/JSON resource type
 * or JPA) maps into this record; the record itself has no framework dependency.
 */
public record IndicatorDefinition(
    UUID id,
    String code, // stable external identifier, e.g. "publications.count"
    String label,
    String description,
    IndicatorValueType valueType,
    IndicatorSemanticType semanticType,
    UnitType unit,
    IndicatorFormat format,
    RenderHint renderHint,
    AggregationPolicy aggregationPolicy,
    RatioPolicy ratioPolicy, // nullable; meaningful only when semanticType == RATIO
    Set<IndicatorDimensionBinding> dimensionBindings, // this indicator's bindings to DimensionDefinitions, by code
    TimePolicy timePolicy,
    IndicatorExecutionBinding executionBinding,
    IndicatorAccessLevel accessLevel,
    IndicatorStatus status,
    int version
) {
    public IndicatorDefinition {
        dimensionBindings = Set.copyOf(dimensionBindings);
    }

    /** This indicator's binding to {@code dimensionCode}, if it binds that dimension. */
    public Optional<IndicatorDimensionBinding> binding(String dimensionCode) {
        return dimensionBindings.stream().filter(b -> b.dimensionCode().equals(dimensionCode)).findFirst();
    }
}
