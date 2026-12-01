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
import lombok.experimental.UtilityClass;
import org.cxbox.core.config.properties.SearchProperties;

/**
 * CXBOX-1456, variant v2: fuzzy "contains" search on top of the PostgreSQL extension {@code pg_trgm}
 * (requires {@code CREATE EXTENSION pg_trgm} - see the demo liquibase changeset).
 * <p>
 * Enabled with the property {@code cxbox.search.fuzzy.enabled=true} in {@code application.yml}
 * (see {@link SearchProperties}); off by default.
 * Threshold of {@code word_similarity} (0..1) - {@code cxbox.search.fuzzy.threshold} (default 0.4).
 * It is NOT wired into the standard {@code contains} filter of tables ({@code MetadataUtils} is unchanged): it is a
 * helper that a service calls explicitly, e.g. in {@code getSpecification} of a {@code suggestionPickList} data
 * source, reading the {@code query} request parameter:
 * <pre>{@code
 * (root, cq, cb) -> FuzzyTextSearch.isEnabled()
 *     ? FuzzyTextSearch.contains(cb, root.get(Client_.fullName), query)
 *     : cb.like(cb.lower(root.get(Client_.fullName)), "%" + query.toLowerCase() + "%")
 * }</pre>
 * PostgreSQL only.
 * <p>
 * Predicate: {@code lower(field) like %value% OR word_similarity(value, lower(field)) >= threshold}.
 * <ul>
 *   <li>the LIKE part keeps the old behaviour (everything found before is still found) and can use a
 *       {@code gin (lower(col) gin_trgm_ops)} index;</li>
 *   <li>the similarity part adds typos, swapped letters, word order, partial words, punctuation, quotes and
 *       dashes differences, ё/е is NOT handled (different letters, only partially similar).</li>
 * </ul>
 * The similarity part is a function call, so it is NOT index-assisted (the {@code <%} operator is not available
 * in JPA Criteria) - on very big tables it is a sequential scan, limited by the LIKE-first paging only partly.
 */
@UtilityClass
public class FuzzyTextSearch {

	private static final double DEFAULT_THRESHOLD = 0.4;

	private static volatile boolean enabled;

	private static volatile double threshold = DEFAULT_THRESHOLD;

	/**
	 * Called by {@link org.cxbox.core.config.SearchConfiguration} with the {@code cxbox.search.fuzzy.*} properties.
	 */
	public static void configure(SearchProperties.Fuzzy settings) {
		enabled = settings.isEnabled();
		threshold = settings.getThreshold();
	}

	/**
	 * @return value of {@code cxbox.search.fuzzy.enabled} (application.yml); {@code false} by default
	 */
	public static boolean isEnabled() {
		return enabled;
	}

	static double threshold() {
		return threshold;
	}

	static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	public static Predicate contains(CriteriaBuilder cb, Path<?> field, String value) {
		String text = value.trim().replaceAll("\\s+", " ").toLowerCase();
		if (text.isEmpty()) {
			return cb.conjunction();
		}
		Expression<String> lowered = cb.lower(field.as(String.class));
		Predicate like = cb.like(lowered, "%" + escapeLike(text) + "%", '\\');
		Expression<Double> similarity = cb.function("word_similarity", Double.class, cb.literal(text), lowered);
		return cb.or(like, cb.greaterThanOrEqualTo(similarity, threshold()));
	}

}
