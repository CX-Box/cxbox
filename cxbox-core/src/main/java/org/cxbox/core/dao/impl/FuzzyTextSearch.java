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

/**
 * CXBOX-1456, variant v2: fuzzy "contains" search on top of the PostgreSQL extension {@code pg_trgm}
 * (requires {@code CREATE EXTENSION pg_trgm} - see the demo liquibase changeset).
 * <p>
 * Enabled with the JVM property {@code -Dcxbox.search.fuzzy=true} (or env {@code CXBOX_SEARCH_FUZZY=true}).
 * Threshold of {@code word_similarity} (0..1) - {@code -Dcxbox.search.fuzzy.threshold=0.4} (default 0.4).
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

	public static final String PROPERTY = "cxbox.search.fuzzy";

	public static final String THRESHOLD_PROPERTY = "cxbox.search.fuzzy.threshold";

	private static final double DEFAULT_THRESHOLD = 0.4;

	public static boolean isEnabled() {
		String value = System.getProperty(PROPERTY, System.getenv("CXBOX_SEARCH_FUZZY"));
		return value != null && !"false".equalsIgnoreCase(value) && !"off".equalsIgnoreCase(value) && !value.isBlank();
	}

	static double threshold() {
		try {
			return Double.parseDouble(System.getProperty(THRESHOLD_PROPERTY, String.valueOf(DEFAULT_THRESHOLD)));
		} catch (NumberFormatException e) {
			return DEFAULT_THRESHOLD;
		}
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
