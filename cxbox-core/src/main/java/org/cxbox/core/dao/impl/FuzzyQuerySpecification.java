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

import jakarta.persistence.criteria.Predicate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.experimental.UtilityClass;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.cxbox.core.controller.param.QueryParameters;
import org.cxbox.core.util.filter.FuzzySearch;
import org.cxbox.core.util.filter.SearchParameter;
import org.springframework.data.jpa.domain.Specification;

/**
 * CXBOX-1456 (v3): builds the condition for the {@code query} parameter of {@code suggestionPickList} from the DTO fields
 * marked with {@link FuzzySearch}. Used by {@code AbstractResponseService} for list and count of every JPA BC.
 */
@UtilityClass
public class FuzzyQuerySpecification {

	public static final String QUERY_PARAMETER = "query";

	private static final Map<Class<?>, List<String>> PATHS_CACHE = new ConcurrentHashMap<>();

	/**
	 * @return the condition, or {@code null} when nothing has to be applied (no {@code query},
	 * no {@link FuzzySearch} fields in the DTO)
	 */
	public static <E> Specification<E> of(Class<?> dtoClass, QueryParameters parameters) {
		if (parameters == null) {
			return null;
		}
		String query = parameters.getParameter(QUERY_PARAMETER);
		if (StringUtils.isBlank(query)) {
			return null;
		}
		List<String> paths = searchPaths(dtoClass);
		if (paths.isEmpty()) {
			return null;
		}
		boolean fuzzy = FuzzyTextSearch.isEnabled();
		return (root, cq, cb) -> cb.or(
				paths.stream()
						.map(path -> fuzzy
								? FuzzyTextSearch.contains(cb, MetadataUtils.getFieldPath(path, root), query)
								: cb.like(cb.lower(MetadataUtils.getFieldPath(path, root).as(String.class)), "%" + FuzzyTextSearch.escapeLike(query.trim().toLowerCase()) + "%", (char) 92))
						.toArray(Predicate[]::new)
		);
	}

	static List<String> searchPaths(Class<?> dtoClass) {
		return PATHS_CACHE.computeIfAbsent(dtoClass, clazz -> FieldUtils.getFieldsListWithAnnotation(clazz, FuzzySearch.class)
				.stream()
				.map(field -> {
					String name = field.getAnnotation(FuzzySearch.class).name();
					SearchParameter searchParameter = field.getAnnotation(SearchParameter.class);
					if (StringUtils.isEmpty(name) && searchParameter != null) {
						name = searchParameter.name();
					}
					return StringUtils.defaultIfEmpty(name, field.getName());
				})
				.distinct()
				.toList());
	}

}
