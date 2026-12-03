package eu.openaire.observatory.domain;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.service.Identifiable;

import java.util.List;

public class UserDashboard implements Identifiable<String> {

    private String id; // owner's normalized email
    private List<DashboardItem> items;
    private List<String> countries; // nullable/empty = no country filter, applies to every item
    private Integer yearFrom; // required only if at least one item's indicator supports a time series
    private Integer yearTo; // required whenever items is non-empty
    private List<SeriesAggregationType> seriesAggregations; // nullable/empty = none requested; each item computes the ones its matched view computes and skips the rest
    private List<AggregationType> allCountriesAggregations; // display preference for the statistics requests; nullable/empty = none; each item asks for the ones its preset offers
    private Boolean wholeScope; // display preference: whether items show the value over the whole scope; null = off
    private Metadata metadata;

    public UserDashboard() {
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public void setId(String id) {
        this.id = id;
    }

    public List<DashboardItem> getItems() {
        return items;
    }

    public void setItems(List<DashboardItem> items) {
        this.items = items;
    }

    public List<String> getCountries() {
        return countries;
    }

    public void setCountries(List<String> countries) {
        this.countries = countries;
    }

    public Integer getYearFrom() {
        return yearFrom;
    }

    public void setYearFrom(Integer yearFrom) {
        this.yearFrom = yearFrom;
    }

    public Integer getYearTo() {
        return yearTo;
    }

    public void setYearTo(Integer yearTo) {
        this.yearTo = yearTo;
    }

    public List<SeriesAggregationType> getSeriesAggregations() {
        return seriesAggregations;
    }

    public void setSeriesAggregations(List<SeriesAggregationType> seriesAggregations) {
        this.seriesAggregations = seriesAggregations;
    }

    public List<AggregationType> getAllCountriesAggregations() {
        return allCountriesAggregations;
    }

    public void setAllCountriesAggregations(List<AggregationType> allCountriesAggregations) {
        this.allCountriesAggregations = allCountriesAggregations;
    }

    public Boolean getWholeScope() {
        return wholeScope;
    }

    public void setWholeScope(Boolean wholeScope) {
        this.wholeScope = wholeScope;
    }

    public Metadata getMetadata() {
        return metadata;
    }

    public void setMetadata(Metadata metadata) {
        this.metadata = metadata;
    }
}
