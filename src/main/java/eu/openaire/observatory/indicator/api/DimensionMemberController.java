package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.dimension.DimensionMember;
import eu.openaire.observatory.indicator.dimension.DimensionMembers;
import eu.openaire.observatory.indicator.dimension.DimensionMemberProviderRegistry;
import eu.openaire.observatory.indicator.model.IndicatorDimensionBinding;
import eu.openaire.observatory.indicator.validation.IndicatorDefinitionLookup;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;

/**
 * Nested under the indicator (rather than a flat {@code /dimensions/{code}/members}) because a
 * dimension's valid members can genuinely differ per indicator — e.g. "classification" members are
 * publication document types for publications.count but dataset document types for datasets.count.
 * {@link DimensionMemberProvider#search} already accepted an indicatorCode for exactly this; this
 * controller is what finally supplies a real one instead of always passing null.
 */
@RestController
@RequestMapping(path = "indicators", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Indicators")
public class DimensionMemberController {

    private final DimensionMemberProviderRegistry dimensionMemberProviderRegistry;
    private final IndicatorDefinitionLookup definitions;

    public DimensionMemberController(DimensionMemberProviderRegistry dimensionMemberProviderRegistry,
                                     IndicatorDefinitionLookup definitions) {
        this.dimensionMemberProviderRegistry = dimensionMemberProviderRegistry;
        this.definitions = definitions;
    }

    @Operation(summary = "Search valid dimension member values for an indicator")
    @GetMapping("{indicatorCode}/dimensions/{code}/members")
    public ResponseEntity<DimensionMembers> getMembers(@PathVariable String indicatorCode,
                                                       @PathVariable String code,
                                                       @RequestParam(defaultValue = "") String search,
                                                       @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(search(indicatorCode, code, search, limit));
    }

    /**
     * The dimension's members matching {@code search}, at most {@code limit} of them. When the
     * indicator's binding for the dimension declares allowed members, only those are returned.
     *
     * @throws eu.openaire.observatory.indicator.validation.UnknownIndicatorException for an unknown indicator code
     */
    DimensionMembers search(String indicatorCode, String dimensionCode, String search, int limit) {
        Optional<IndicatorDimensionBinding> restricted = definitions.getRequired(indicatorCode).binding(dimensionCode)
            .filter(binding -> !binding.allowedMembers().isEmpty());
        if (restricted.isEmpty()) {
            return dimensionMemberProviderRegistry.search(dimensionCode, indicatorCode, search, limit);
        }
        // Reads every matching member before narrowing, so the limit counts allowed members only.
        List<DimensionMember> members = dimensionMemberProviderRegistry
            .search(dimensionCode, indicatorCode, search, Integer.MAX_VALUE).members().stream()
            .filter(member -> restricted.get().permits(member.code()))
            .limit(limit)
            .toList();
        return new DimensionMembers(members);
    }
}
