package eu.openaire.observatory.indicator.dimension;

import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.AccessStatus;
import org.springframework.stereotype.Service;

/** The {@link AccessStatus} members of the "accessStatus" dimension. */
@Service
public class AccessStatusDimensionMemberProvider extends EnumDimensionMemberProvider<AccessStatus> {

    public AccessStatusDimensionMemberProvider() {
        super(IndicatorCodes.ACCESS_STATUS_DIMENSION, AccessStatus.class, AccessStatus::label);
    }
}
