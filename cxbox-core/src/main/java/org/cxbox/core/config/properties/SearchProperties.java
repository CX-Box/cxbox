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
 * CXBOX-1456: settings of the fuzzy search helper {@link org.cxbox.core.dao.impl.FuzzyTextSearch}.
 * <pre>
 * cxbox:
 *   search:
 *     fuzzy:
 *       enabled: true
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
		 * Minimal {@code word_similarity} (0..1) for a row to be found ({@code cxbox.search.fuzzy.threshold}).
		 */
		private double threshold = 0.4;
	}

}
