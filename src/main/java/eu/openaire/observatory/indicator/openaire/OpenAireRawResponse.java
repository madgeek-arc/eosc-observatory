package eu.openaire.observatory.indicator.openaire;

import java.util.List;

/**
 * Response of a GET .../raw?json=... call: one entry per requested series, each a list of rows, each a
 * list of the selected columns in order.
 */
public record OpenAireRawResponse(List<List<List<String>>> data) {
}
