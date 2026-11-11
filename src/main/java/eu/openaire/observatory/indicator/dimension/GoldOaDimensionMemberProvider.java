package eu.openaire.observatory.indicator.dimension;

import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.BooleanFlag;
import org.springframework.stereotype.Service;

/** The {@link BooleanFlag} members of the "goldOA" dimension. */
@Service
public class GoldOaDimensionMemberProvider extends EnumDimensionMemberProvider<BooleanFlag> {

    public GoldOaDimensionMemberProvider() {
        super(IndicatorCodes.GOLD_OA_DIMENSION, BooleanFlag.class, BooleanFlag::label);
    }
}
