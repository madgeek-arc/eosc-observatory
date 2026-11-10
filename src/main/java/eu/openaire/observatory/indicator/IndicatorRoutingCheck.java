package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.handler.IndicatorQueryHandler;
import eu.openaire.observatory.indicator.handler.IndicatorQueryHandlerRegistry;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.IndicatorExecutionBinding;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Fails application startup when a catalog definition routes to a handler that does not exist, or
 * to a {@code providerIndicatorKey} its handler cannot execute — mistakes that would otherwise only
 * surface when that indicator is first queried.
 */
@Component
public class IndicatorRoutingCheck {

    public IndicatorRoutingCheck(IndicatorDefinitionCatalog catalog, IndicatorQueryHandlerRegistry handlers) {
        verify(catalog.getAll(), handlers);
    }

    static void verify(List<IndicatorDefinition> definitions, IndicatorQueryHandlerRegistry handlers) {
        List<String> problems = new ArrayList<>();
        for (IndicatorDefinition definition : definitions) {
            IndicatorExecutionBinding binding = definition.executionBinding();
            Optional<IndicatorQueryHandler> handler = handlers.find(binding.handlerKey());
            if (handler.isEmpty()) {
                problems.add("%s: no handler '%s'".formatted(definition.code(), binding.handlerKey()));
            } else if (!handler.get().supportedIndicatorKeys().contains(binding.providerIndicatorKey())) {
                problems.add("%s: handler '%s' does not support providerIndicatorKey '%s'"
                    .formatted(definition.code(), binding.handlerKey(), binding.providerIndicatorKey()));
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Indicator catalog routing is broken: " + String.join("; ", problems));
        }
    }
}
