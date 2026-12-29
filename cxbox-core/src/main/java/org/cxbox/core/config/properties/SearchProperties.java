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

package org.cxbox.core.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * CXBOX-1456: settings of the fuzzy search {@link org.cxbox.core.dao.impl.FuzzyTextSearch}.
 * <pre>
 * cxbox:
 *   search:
 *     fuzzy:
 *       enabled: true
 *       typo-enabled: true
 *       typo-threshold: 0.35
 *       dictionary-fuse-threshold: 0.35
 *       typo-max-distance: 2
 *       typo-fallback-below: 1
 * </pre>
 * As any Spring property it can be given in {@code application.yml}, as {@code -Dcxbox.search.fuzzy.enabled=true}
 * or as the environment variable {@code CXBOX_SEARCH_FUZZY_ENABLED=true}.
 */
@Getter
@Setter
@ConfigurationProperties("cxbox.search")
public class SearchProperties {

	private Fuzzy fuzzy = new Fuzzy();

	@Getter
	@Setter
	public static class Fuzzy {

		/**
		 * Whether the fuzzy search is on. Off by default.
		 */
		private boolean enabled = false;

		/**
		 * Enables typo fallback when the exact stage finds fewer matches than {@code typoFallbackBelow}.
		 * The database fallback requires PostgreSQL with {@code pg_trgm} and {@code fuzzystrmatch}. Off by default.
		 */
		private boolean typoEnabled = false;

		/**
		 * Trigram similarity threshold (0..1) for typo candidates. PostgreSQL reads it through
		 * {@code pg_trgm.word_similarity_threshold}. Lower values admit more candidates.
		 */
		private double typoThreshold = 0.35;

		/**
		 * Fuse.js threshold (0..1) for client-side dictionary search, published in the demo login response.
		 * Higher values allow less similar text matches.
		 */
		private double dictionaryFuseThreshold = 0.35;

		/**
		 * Maximal edit distance (Levenshtein) between a query token and the closest word of the value, for query
		 * tokens of {@code 2 * minTypoTokenLength} letters and longer; shorter tokens allow 1 edit.
		 */
		private int typoMaxDistance = 2;

		/**
		 * The typo stage runs when the exact stage returned fewer rows than this number. 1 means "nothing found".
		 */
		private int typoFallbackBelow = 1;

		/**
		 * Query tokens shorter than this are not compared by edit distance (only as the exact substring).
		 */
		private int minTypoTokenLength = 3;

		/**
		 * Maximal number of tokens taken from the query (the rest is ignored).
		 */
		private int maxTokens = 10;

		/**
		 * Maximal length of one query token (longer tokens are cut).
		 */
		private int maxTokenLength = 64;

	}

}
