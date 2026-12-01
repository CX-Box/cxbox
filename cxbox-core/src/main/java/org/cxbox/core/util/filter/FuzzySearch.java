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

package org.cxbox.core.util.filter;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * CXBOX-1456: marks a String DTO field as searchable by the {@code query} request parameter that
 * {@code suggestionPickList} fields send. When the feature flag {@code cxbox.search.fuzzy} is on, the core adds to the
 * list/count query of the BC a condition: at least one of the marked fields contains all words of {@code query}
 * (see {@link org.cxbox.core.dao.impl.FuzzyTextSearch}). Nothing has to be written in {@code getSpecification}.
 * <p>
 * Only DTO classes with at least one marked field are affected (opt-in); without {@code query} nothing changes.
 * With the flag off a plain case-insensitive "contains" is applied, with the flag on - the fuzzy search.
 * Works for services based on {@link org.cxbox.core.crudma.impl.AbstractResponseService} (JPA entities).
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface FuzzySearch {

	/**
	 * A path to the String field on the JPA entity. Empty - {@link SearchParameter#name()} of the same DTO field is used,
	 * and if it is empty too - the name of the DTO field.
	 *
	 * @return Dot notation path e.g. entityField.associationField.
	 */
	String name() default "";

}
