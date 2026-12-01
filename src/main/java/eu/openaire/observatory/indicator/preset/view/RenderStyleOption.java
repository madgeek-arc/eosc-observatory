package eu.openaire.observatory.indicator.preset.view;

import com.fasterxml.jackson.annotation.JsonInclude;

import eu.openaire.observatory.indicator.model.IndicatorFormat;

/**
 * One entry in a {@link PresetView#renderStyles()} switcher: the {@link RenderStyle} to draw,
 * paired with the caption the UI shows for it (a tab/button label). {@code label} is required
 * whenever a view offers more than one style; a view with a single style may leave it
 * {@code null} — there's nothing to switch between, so no caption is needed.
 *
 * <p>{@code displayFormat} is set when this style displays its values in a different format than
 * the view's payload — e.g. {@code percentage} for a style that draws each member's share of the
 * counts it receives. {@code null} (omitted from the wire) means the view's {@code format} applies.
 */
public record RenderStyleOption(
    RenderStyle style,
    @JsonInclude(JsonInclude.Include.NON_NULL) String label,
    @JsonInclude(JsonInclude.Include.NON_NULL) IndicatorFormat displayFormat
) {
    public RenderStyleOption {
        if (style == null) {
            throw new IllegalArgumentException("RenderStyleOption.style cannot be null");
        }
    }

    public RenderStyleOption(RenderStyle style, String label) {
        this(style, label, null);
    }

    /** A copy whose {@code displayFormat} is {@code percentage} when {@code style} derives shares and none is set. */
    public RenderStyleOption withDerivedDisplayFormat() {
        return displayFormat == null && style.derivesShare()
            ? new RenderStyleOption(style, label, IndicatorFormat.PERCENTAGE)
            : this;
    }
}
