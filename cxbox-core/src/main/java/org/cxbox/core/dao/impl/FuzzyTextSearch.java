/*
 * © OOO "SI IKS LAB", 2022-2025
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
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.cxbox.core.config.properties.SearchProperties;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;

/**
 * CXBOX-1456, variant v2: fuzzy "contains" search for suggestionPickList (and any other service that calls it).
 * <p>
 * Enabled with {@code cxbox.search.fuzzy.enabled=true} ({@code CXBOX_SEARCH_FUZZY_ENABLED=true}), off by default.
 * <p>
 * The search is two-staged:
 * <ol>
 *   <li><b>Exact stage</b> (PostgreSQL and Oracle, {@link #contains}): normalize the query - lower case, ё→е,
 *       split into tokens by everything that is not a letter or digit (punctuation, quotes, dashes, extra spaces are
 *       separators) - then AND over the tokens, each token is a substring of the normalized value:
 *       {@code translate(lower(col),'Ёё','ее') LIKE '%token%'}. Case, ё/е, punctuation and word order do not
 *       matter. No extension is needed.</li>
 *   <li><b>Typo stage</b> (PostgreSQL only, {@code cxbox.search.fuzzy.typo-enabled=true}, needs {@code pg_trgm} and
 *       {@code fuzzystrmatch}, see {@link #typoPredicate}): candidates by the index-assisted operator
 *       {@code token <% value}, then exact check and ranking by the edit distance (Levenshtein) to the words of the
 *       value. It runs as a fallback when the exact stage finds fewer rows than the configured minimum.</li>
 * </ol>
 * Not wired into the standard {@code contains} filter of tables; a service calls it explicitly.
 */
@UtilityClass
public class FuzzyTextSearch {

	private static final Pattern NON_TOKEN = Pattern.compile("[^\\p{L}\\p{N}]+");

	/**
	 * Words of the normalized value, PostgreSQL. Splits by white space, ASCII punctuation and
	 * typographic quotes/dashes. Works in any database locale (unlike {@code [:alnum:]}, which does not know
	 * Cyrillic in the {@code C} locale).
	 */
	private static final String WORDS =
			"regexp_split_to_table(?, '[[:space:][:punct:]«»“”„‘’—–]+') AS w(word)";

	private static volatile SearchProperties.Fuzzy settings = new SearchProperties.Fuzzy();

	/**
	 * Called by {@link org.cxbox.core.config.SearchConfiguration} with the {@code cxbox.search.fuzzy.*} properties.
	 */
	public static void configure(SearchProperties.Fuzzy newSettings) {
		settings = newSettings;
	}

	static SearchProperties.Fuzzy getSettings() {
		return settings;
	}

	/**
	 * @return value of {@code cxbox.search.fuzzy.enabled} (application.yml); {@code false} by default
	 */
	public static boolean isEnabled() {
		return settings.isEnabled();
	}

	/**
	 * @return value of {@code cxbox.search.fuzzy.typo-enabled}; {@code false} by default
	 */
	public static boolean isTypoEnabled() {
		return settings.isEnabled() && settings.isTypoEnabled();
	}

	/**
	 * Normalized search tokens: lower case, ё→е, split by every character that is not a letter or a digit, NFKC,
	 * deduplicated, at most {@code maxTokens}, each cut to {@code maxTokenLength}.
	 *
	 * @param query the text typed by the user (may be null)
	 */
	public static List<String> tokens(String query) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		int maxTokens = Math.max(1, settings.getMaxTokens());
		int maxLength = Math.max(1, settings.getMaxTokenLength());
		Set<String> result = new LinkedHashSet<>();
		for (String token : NON_TOKEN.split(normalize(query))) {
			if (!token.isEmpty() && result.size() < maxTokens) {
				result.add(token.substring(0, token.offsetByCodePoints(0, Math.min(length(token), maxLength))));
			}
		}
		return new ArrayList<>(result);
	}

	static String normalize(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFKC)
				.replace('Ё', 'е')
				.replace('ё', 'е')
				.toLowerCase(Locale.ROOT);
	}

	/**
	 * Words of a column value, the same way as {@link #tokens(String)} but without limits (reference model of the SQL
	 * side, used by tests and documentation).
	 */
	public static List<String> valueTokens(String value) {
		if (value == null || value.isBlank()) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (String token : NON_TOKEN.split(normalize(value))) {
			if (!token.isEmpty()) {
				result.add(token);
			}
		}
		return result;
	}

	/**
	 * Reference model of the exact stage: every query token is a substring of a word of the value.
	 */
	public static boolean exactMatches(String value, String query) {
		List<String> tokens = tokens(query);
		if (tokens.isEmpty()) {
			return true;
		}
		List<String> words = valueTokens(value);
		for (String token : tokens) {
			if (words.stream().noneMatch(w -> w.contains(token))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Reference model of the typo stage (the edit-distance part; the trigram pre-filter only narrows candidates):
	 * every query token matches as a substring or is a fuzzy token (3+ letters) within the allowed edit distance.
	 */
	public static boolean typoMatches(String value, String query) {
		List<String> tokens = tokens(query);
		if (tokens.isEmpty()) {
			return true;
		}
		List<String> words = valueTokens(value);
		for (String token : tokens) {
			if (words.stream().anyMatch(w -> w.contains(token))) {
				continue;
			}
			if (!isFuzzyToken(token) || minDistance(token, words) > allowedDistance(length(token))) {
				return false;
			}
		}
		return true;
	}

	static boolean isFuzzyToken(String token) {
		int length = length(token);
		return length >= Math.max(1, settings.getMinTypoTokenLength())
				&& length <= 255
				&& token.codePoints().allMatch(Character::isLetter)
				&& allowedDistance(length) > 0;
	}

	private static int length(String text) {
		return text.codePointCount(0, text.length());
	}

	/**
	 * Maximal edit distance for a fuzzy token: {@code typoMaxDistance} for tokens of {@code 2 * minTypoTokenLength}
	 * letters and longer (6+ by default), 1 edit for shorter ones (3-5 letters): one edit in a 4-letter word is
	 * already 25% of it, two edits would match unrelated words.
	 */
	static int allowedDistance(int tokenLength) {
		int configured = Math.max(0, settings.getTypoMaxDistance());
		int transition = 2 * Math.max(1, settings.getMinTypoTokenLength());
		return tokenLength >= transition ? configured : Math.min(1, configured);
	}

	static int minDistance(String token, List<String> words) {
		int best = Integer.MAX_VALUE;
		for (String word : words) {
			best = Math.min(best, levenshtein(token, word));
		}
		return best;
	}

	static int levenshtein(String a, String b) {
		int[] source = a.codePoints().toArray();
		int[] target = b.codePoints().toArray();
		int[] previous = new int[target.length + 1];
		int[] current = new int[target.length + 1];
		for (int j = 0; j <= target.length; j++) {
			previous[j] = j;
		}
		for (int i = 1; i <= source.length; i++) {
			current[0] = i;
			for (int j = 1; j <= target.length; j++) {
				int cost = source[i - 1] == target[j - 1] ? 0 : 1;
				current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
			}
			int[] tmp = previous;
			previous = current;
			current = tmp;
		}
		return previous[target.length];
	}

	static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	/**
	 * SQL side normalization of a column: {@code translate(lower(col), 'Ёё', 'ее')}. The index must be built on the
	 * same expression, e.g. {@code CREATE INDEX ... USING gin (translate(lower(col), 'Ёё', 'ее') gin_trgm_ops)}.
	 */
	public static Expression<String> normalized(CriteriaBuilder cb, Path<?> field) {
		return cb.function(
				"translate",
				String.class,
				cb.lower(field.as(String.class)),
				cb.literal("Ёё"),
				cb.literal("ее")
		);
	}

	/**
	 * Exact stage predicate for JPA Criteria (PostgreSQL and Oracle):
	 * {@code translate(lower(col),'Ёё','ее') LIKE '%token%' ESCAPE '\'} for every query token, joined with AND.
	 * When {@code cxbox.search.fuzzy.enabled=false} a single {@code lower(col) LIKE '%value%'} keeps the old behaviour.
	 */
	public static Predicate contains(CriteriaBuilder cb, Path<?> field, String value) {
		if (!isEnabled()) {
			String text = value == null ? "" : value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
			if (text.isEmpty()) {
				return cb.conjunction();
			}
			return cb.like(cb.lower(field.as(String.class)), "%" + escapeLike(text) + "%", '\\');
		}
		List<String> tokens = tokens(value);
		if (tokens.isEmpty()) {
			return cb.conjunction();
		}
		return exactPredicate(cb, field, tokens);
	}

	static Predicate exactPredicate(CriteriaBuilder cb, Path<?> field, List<String> tokens) {
		Expression<String> normalized = normalized(cb, field);
		Predicate result = cb.conjunction();
		for (String token : tokens) {
			result = cb.and(result, cb.like(normalized, "%" + escapeLike(token) + "%", '\\'));
		}
		return result;
	}

	/** Each token must match at least one field, which can differ between tokens. */
	static Predicate matchFields(CriteriaBuilder cb, List<? extends Path<?>> fields, List<String> tokens, boolean typos) {
		Predicate result = cb.conjunction();
		for (String token : tokens) {
			Predicate[] alternatives = fields.stream()
					.map(field -> typos ? typoPredicate(cb, field, List.of(token)) : exactPredicate(cb, field, List.of(token)))
					.toArray(Predicate[]::new);
			result = cb.and(result, cb.or(alternatives));
		}
		return result;
	}

	/**
	 * Typo stage predicate (PostgreSQL, needs {@code pg_trgm} and {@code fuzzystrmatch}). For every query token:
	 * <ul>
	 *   <li>fuzzy token (3+ letters): exact substring or {@code token <% normalized_value} (word similarity,
	 *       supported by the GIN trigram index;
	 *       the threshold is {@code pg_trgm.word_similarity_threshold}, set by {@link FuzzySearchService} per
	 *       transaction) AND some word of the value is within the allowed edit distance
	 *       ({@code levenshtein_less_equal});</li>
	 *   <li>shorter token or number: exact substring.</li>
	 * </ul>
	 *
	 * @throws IllegalStateException if the criteria builder is not a Hibernate one
	 */
	public static Predicate typoPredicate(CriteriaBuilder cb, Path<?> field, List<String> tokens) {
		HibernateCriteriaBuilder hcb = hibernate(cb);
		Expression<String> normalized = normalized(cb, field);
		Predicate result = cb.conjunction();
		for (String token : tokens) {
			Predicate exact = cb.like(normalized, "%" + escapeLike(token) + "%", '\\');
			if (!isFuzzyToken(token)) {
				result = cb.and(result, exact);
				continue;
			}
			int max = allowedDistance(length(token));
			Expression<Boolean> similar = hcb.sql("(? <% ?)", Boolean.class, cb.literal(token), normalized);
			Expression<Boolean> close = hcb.sql(
					"EXISTS (SELECT 1 FROM " + WORDS + " WHERE CASE WHEN length(w.word) <= 255 THEN "
							+ "levenshtein_less_equal(?, w.word, ?) <= ? ELSE false END)",
					Boolean.class,
					normalized,
					cb.literal(token),
					cb.literal(max),
					cb.literal(max)
			);
			result = cb.and(result, cb.or(exact, cb.and(cb.isTrue(similar), cb.isTrue(close))));
		}
		return result;
	}

	/**
	 * Order of the typo stage: the sum over the fuzzy tokens of the minimal edit distance to a word of the value, so
	 * "Фёдоров" (1 edit) goes before "Фёдор" (2 edits) for the query "федров".
	 *
	 * @return the order, or {@code null} when the query has no fuzzy tokens
	 */
	public static Order typoOrder(CriteriaBuilder cb, Path<?> field, List<String> tokens) {
		return typoOrderForFields(cb, List.of(field), tokens);
	}

	static Order typoOrderForFields(CriteriaBuilder cb, List<? extends Path<?>> fields, List<String> tokens) {
		HibernateCriteriaBuilder hcb = hibernate(cb);
		Expression<Integer> sum = null;
		for (String token : tokens) {
			if (!isFuzzyToken(token)) {
				continue;
			}
			int max = allowedDistance(length(token));
			Expression<Integer> best = null;
			for (Path<?> field : fields) {
				Expression<String> normalized = normalized(cb, field);
				Expression<Integer> editDistance = hcb.sql(
						"(SELECT min(CASE WHEN length(w.word) <= 255 THEN levenshtein_less_equal(?, w.word, ?) END) FROM "
								+ WORDS + ")",
						Integer.class, cb.literal(token), cb.literal(max), normalized);
				Expression<Integer> distance = cb.<Integer>selectCase()
						.when(cb.like(normalized, "%" + escapeLike(token) + "%", '\\'), 0)
						.otherwise(editDistance);
				best = best == null ? distance : hcb.sql("least(?, ?)", Integer.class, best, distance);
			}
			sum = sum == null ? best : cb.sum(sum, best);
		}
		return sum == null ? null : cb.asc(sum);
	}

	private static HibernateCriteriaBuilder hibernate(CriteriaBuilder cb) {
		if (cb instanceof HibernateCriteriaBuilder hcb) {
			return hcb;
		}
		throw new IllegalStateException("Typo search needs a Hibernate CriteriaBuilder, got " + cb.getClass());
	}

}
