package eu.openaire.observatory.service;

import eu.openaire.observatory.domain.DashboardItem;
import eu.openaire.observatory.domain.Metadata;
import eu.openaire.observatory.domain.User;
import eu.openaire.observatory.domain.UserDashboard;
import eu.openaire.observatory.indicator.preset.view.PresetView;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.preset.IndicatorPreset;
import eu.openaire.observatory.indicator.preset.IndicatorPresetCatalog;
import eu.openaire.observatory.indicator.preset.PresetQueryService;
import eu.openaire.observatory.indicator.preset.PresetScope;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.utils.UserIds;
import gr.uoa.di.madgik.catalogue.exception.ValidationException;
import gr.uoa.di.madgik.catalogue.service.ModelResponseValidator;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import gr.uoa.di.madgik.registry.service.*;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** One dashboard per user, keyed by the owner's normalized email. Private to its owner. */
@Service
public class UserDashboardService extends AbstractCrudService<UserDashboard> {

    private static final String RESOURCE_TYPE = "user_dashboard";

    private final PresetQueryService presetQueries;
    private final ActorContext actorContext;
    private final IndicatorPresetCatalog presetCatalog;

    public UserDashboardService(PresetQueryService presetQueries,
                                ActorContext actorContext,
                                IndicatorPresetCatalog presetCatalog,
                                ResourceTypeService resourceTypeService,
                                ResourceService resourceService,
                                SearchService searchService,
                                VersionService versionService,
                                ParserService parserService,
                                ModelResponseValidator validator) {
        super(resourceTypeService, resourceService, searchService, versionService, parserService, validator);
        this.presetQueries = presetQueries;
        this.actorContext = actorContext;
        this.presetCatalog = presetCatalog;
    }

    @Override
    public String createId(UserDashboard resource) {
        return resource.getId();
    }

    @Override
    public String getResourceType() {
        return RESOURCE_TYPE;
    }

    /** Never persists on read — a user with no saved dashboard yet just sees an empty one. */
    public UserDashboard getOrCreateForCurrentUser(Authentication authentication) {
        return getOrCreate(User.getId(authentication));
    }

    /** Admin/support variant of {@link #getOrCreateForCurrentUser}: reads any user's dashboard by id. */
    public UserDashboard getOrCreate(String ownerId) {
        String id = UserIds.normalize(ownerId);
        try {
            UserDashboard dashboard = get(id);
            dashboard.setSeriesAggregations(presetSeriesAggregations(dashboard.getSeriesAggregations()));
            return dashboard;
        } catch (ResourceNotFoundException e) {
            UserDashboard dashboard = new UserDashboard();
            dashboard.setId(id);
            dashboard.setItems(List.of());
            return dashboard;
        }
    }

    /** Replaces the current user's full dashboard (items plus shared filters) in one call. */
    public UserDashboard save(Authentication authentication, UserDashboard request) {
        return save(User.getId(authentication), authentication, request);
    }

    /**
     * Admin/support variant of {@link #save(Authentication, UserDashboard)} for {@code ownerId}.
     * {@code actor} is recorded as the one who performed the write. {@code id}/{@code metadata} on
     * {@code request} are ignored.
     */
    public UserDashboard save(String ownerId, Authentication actor, UserDashboard request) {
        String id = UserIds.normalize(ownerId);

        UserDashboard dashboard = normalizeAndValidate(request);
        dashboard.setId(id);

        try {
            UserDashboard existing = get(id);
            Metadata metadata = existing.getMetadata();
            metadata.setModifiedBy(User.getId(actor));
            metadata.setModificationDate(new Date());
            dashboard.setMetadata(metadata);
            return update(id, dashboard);
        } catch (ResourceNotFoundException e) {
            dashboard.setMetadata(new Metadata(actor));
            return add(dashboard);
        }
    }

    private UserDashboard normalizeAndValidate(UserDashboard request) {
        List<DashboardItem> items = request.getItems() == null ? List.of() : request.getItems();
        List<String> countries = request.getCountries();
        Integer yearFrom = request.getYearFrom();
        Integer yearTo = request.getYearTo();
        List<SeriesAggregationType> seriesAggregations = presetSeriesAggregations(request.getSeriesAggregations());
        PresetScope scope = new PresetScope(countries, yearFrom, yearTo, seriesAggregations);

        List<IndicatorPreset> presets = new ArrayList<>();
        for (DashboardItem item : items) {
            if (item.getIndicatorId() == null || item.getIndicatorId().isBlank()) {
                throw new ValidationException("Dashboard item indicatorId must not be null");
            }
            IndicatorPreset preset = presetCatalog.get(item.getIndicatorId());
            if (preset == null) {
                throw new ValidationException("Unknown indicator id: " + item.getIndicatorId());
            }
            presets.add(preset);
        }

        Set<String> seenIds = new HashSet<>();
        List<DashboardItem> normalized = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            DashboardItem item = items.get(i);
            IndicatorPreset preset = presets.get(i);
            // One list is shared by every item: each computes the series aggregations its view allows and skips the rest.
            presetQueries.compile(preset, presetQueries.applicableScope(preset, scope), actorContext);

            String itemId = (item.getId() == null || item.getId().isBlank())
                    ? UUID.randomUUID().toString()
                    : item.getId();
            if (!seenIds.add(itemId)) {
                throw new ValidationException("Duplicate dashboard item id: " + itemId);
            }
            item.setId(itemId);
            normalized.add(item);
        }

        UserDashboard dashboard = new UserDashboard();
        dashboard.setItems(normalized);
        dashboard.setCountries(countries);
        dashboard.setYearFrom(yearFrom);
        dashboard.setYearTo(yearTo);
        dashboard.setSeriesAggregations(seriesAggregations);
        dashboard.setAllCountriesAggregations(request.getAllCountriesAggregations());
        dashboard.setWholeScope(request.getWholeScope());
        return dashboard;
    }

    /**
     * {@code seriesAggregations} without the types no preset indicator offers, so a stored list never
     * makes a preset query fail; null stays null.
     */
    private static List<SeriesAggregationType> presetSeriesAggregations(List<SeriesAggregationType> seriesAggregations) {
        return seriesAggregations == null ? null
                : seriesAggregations.stream().filter(PresetView.SERIES_AGGREGATIONS::contains).toList();
    }
}
