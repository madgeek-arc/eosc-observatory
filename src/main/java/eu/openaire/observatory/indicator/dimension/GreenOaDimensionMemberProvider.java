package eu.openaire.observatory.indicator.dimension;

import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.BooleanFlag;
import org.springframework.stereotype.Service;

/** The {@link BooleanFlag} members of the "greenOA" dimension. */
@Service
public class GreenOaDimensionMemberProvider extends EnumDimensionMemberProvider<BooleanFlag> {

    public GreenOaDimensionMemberProvider() {
        super(IndicatorCodes.GREEN_OA_DIMENSION, BooleanFlag.class, BooleanFlag::label);
    }
}
