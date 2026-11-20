package eu.openaire.observatory.indicator.model;

/** Value type, unit and display format of the values a query returns. */
public record ResultShape(IndicatorValueType valueType, UnitType unit, IndicatorFormat format) {

    public boolean numeric() {
        return valueType == IndicatorValueType.INTEGER || valueType == IndicatorValueType.DECIMAL;
    }
}
