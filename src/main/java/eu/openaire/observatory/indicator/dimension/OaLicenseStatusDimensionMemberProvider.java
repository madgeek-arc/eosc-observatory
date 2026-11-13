package eu.openaire.observatory.indicator.dimension;

import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.OaLicenseStatus;
import org.springframework.stereotype.Service;

/** The {@link OaLicenseStatus} members of the "oaLicenseStatus" dimension. */
@Service
public class OaLicenseStatusDimensionMemberProvider extends EnumDimensionMemberProvider<OaLicenseStatus> {

    public OaLicenseStatusDimensionMemberProvider() {
        super(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, OaLicenseStatus.class, OaLicenseStatus::label, OaLicenseStatus::group);
    }
}
