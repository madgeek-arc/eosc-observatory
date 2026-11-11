package eu.openaire.observatory.indicator.handler;

import eu.openaire.observatory.indicator.support.KeyedRegistry;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class IndicatorQueryHandlerRegistry {

    private final KeyedRegistry<String, IndicatorQueryHandler> handlers;

    public IndicatorQueryHandlerRegistry(List<IndicatorQueryHandler> handlers) {
        this.handlers = new KeyedRegistry<>(handlers, IndicatorQueryHandler::handlerKey);
    }

    /** @throws IllegalStateException when no handler is registered under {@code handlerKey} */
    public IndicatorQueryHandler getRequired(String handlerKey) {
        return handlers.getRequired(handlerKey, key -> new IllegalStateException("No indicator handler registered for key " + key));
    }

    public Optional<IndicatorQueryHandler> find(String handlerKey) {
        return handlers.find(handlerKey);
    }
}
