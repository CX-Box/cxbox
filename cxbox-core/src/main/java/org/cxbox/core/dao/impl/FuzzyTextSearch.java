/*
 * © OOO "SI IKS LAB", 2022-2023
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.cxbox.core.dao.impl;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import lombok.experimental.UtilityClass;
import org.cxbox.core.config.properties.SearchProperties;

/**
 * CXBOX-1456, variant v1: "fuzzy" contains-search built only from standard PostgreSQL functions
 * (lower, translate, like) - no extensions and no DBA involvement are required.
 * <p>
 * Enabled with the property {@code cxbox.search.fuzzy.enabled=true} in {@code application.yml}
 * (see {@link SearchProperties}); off by default.
 * It is NOT wired into the standard {@code contains} filter of tables ({@code MetadataUtils} is unchanged): it is a
 * helper that a service calls explicitly, e.g. in {@code getSpecification} of a {@code suggestionPickList} data
 * source, reading the {@code query} request parameter:
 * <pre>{@code
 * (root, cq, cb) -> FuzzyTextSearch.isEnabled()
 *     ? FuzzyTextSearch.contains(cb, root.get(Client_.fullName), query)
 *     : cb.like(cb.lower(root.get(Client_.fullName)), "%" + query.toLowerCase() + "%")
 * }</pre>
 * Works only on PostgreSQL ({@code translate} is also available in Oracle, but this was not checked).
 * <p>
 * What it does compared to the old {@code contains}:
 * <ul>
 *   <li>the search text is split into words; every word must be found in the field (AND), in any order and place;</li>
 *   <li>runs of spaces / tabs / line breaks / NBSP in the search text (typical for copy-paste) are ignored;</li>
 *   <li>"ё" equals "е", typographic dashes (en dash, em dash, minus) equal "-", typographic quotes equal plain quotes.</li>
 * </ul>
 * What it can NOT do: typos, transpositions, morphology (word forms), transliteration, ranking.
 */
@UtilityClass
public class FuzzyTextSearch {

	private static volatile boolean enabled;

	/** yo, en dash, em dash, minus, non-breaking hyphen, guillemets, curly double quotes, curly single quotes, NBSP. */
	private static final String FROM = "ё–—−‑«»“”„‘’ ";

	private static final String TO = "е----\"\"\"\"\"'' ";

	/**
	 * Called by {@link org.cxbox.core.config.SearchConfiguration} with the {@code cxbox.search.fuzzy.*} properties.
	 */
	public static void configure(SearchProperties.Fuzzy settings) {
		enabled = settings.isEnabled();
	}

	/**
	 * @return value of {@code cxbox.search.fuzzy.enabled} (application.yml); {@code false} by default
	 */
	public static boolean isEnabled() {
		return enabled;
	}

	/** Same normalization as in the database expression {@link #normalizeField}, applied to a java string. */
	static String normalizeText(String text) {
		StringBuilder sb = new StringBuilder(text.length());
		for (char c : text.toLowerCase().toCharArray()) {
			int idx = FROM.indexOf(c);
			sb.append(idx >= 0 ? TO.charAt(idx) : c);
		}
		return sb.toString();
	}

	static List<String> tokens(String text) {
		List<String> result = new ArrayList<>();
		for (String token : normalizeText(text).split("[\\s\\u00a0]+")) {
			if (!token.isEmpty()) {
				result.add(token);
			}
		}
		return result;
	}

	static Expression<String> normalizeField(CriteriaBuilder cb, Path<?> field) {
		return cb.function(
				"translate", String.class, cb.lower(field.as(String.class)), cb.literal(FROM), cb.literal(TO)
		);
	}

	static String escapeLike(String token) {
		return token.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	public static Predicate contains(CriteriaBuilder cb, Path<?> field, String value) {
		List<String> tokens = tokens(value);
		if (tokens.isEmpty()) {
			return cb.conjunction();
		}
		Expression<String> normalized = normalizeField(cb, field);
		return cb.and(
				tokens.stream().map(t -> cb.like(normalized, "%" + escapeLike(t) + "%", '\\')).toArray(Predicate[]::new)
		);
	}

}
