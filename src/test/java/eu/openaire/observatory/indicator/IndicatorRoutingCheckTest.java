package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.handler.IndicatorQueryHandler;
import eu.openaire.observatory.indicator.handler.IndicatorQueryHandlerRegistry;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IndicatorRoutingCheckTest {

    private static IndicatorQueryHandlerRegistry registryWith(String handlerKey, Set<String> keys) {
        IndicatorQueryHandler handler = mock(IndicatorQueryHandler.class);
        when(handler.handlerKey()).thenReturn(handlerKey);
        when(handler.supportedIndicatorKeys()).thenReturn(keys);
        return new IndicatorQueryHandlerRegistry(List.of(handler));
    }

    /** The fixture routes to handlerKey {@code code} and providerIndicatorKey {@code code}. */
    private static final IndicatorDefinition DEFINITION = IndicatorFixtures.countIndicator("k");

    @Test
    void acceptsDefinitionsRoutedToASupportedKey() {
        assertThatCode(() -> IndicatorRoutingCheck.verify(
            List.of(DEFINITION), registryWith("k", Set.of("k")))).doesNotThrowAnyException();
    }

    @Test
    void rejectsAnUnknownHandler() {
        assertThatThrownBy(() -> IndicatorRoutingCheck.verify(
            List.of(DEFINITION), registryWith("h", Set.of("k"))))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("no handler 'k'");
    }

    @Test
    void rejectsAProviderKeyTheHandlerCannotExecute() {
        assertThatThrownBy(() -> IndicatorRoutingCheck.verify(
            List.of(DEFINITION), registryWith("k", Set.of("other"))))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("does not support providerIndicatorKey 'k'");
    }
}
