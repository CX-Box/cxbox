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

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.SingularAttribute;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.cxbox.api.data.dao.SpecificationUtils;
import org.cxbox.core.crudma.bc.BusinessComponent;
import org.cxbox.core.util.filter.FuzzySearch;
import org.hibernate.Session;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.util.ReflectionUtils;

/**
 * Applies the BC's annotated DTO fields to free-text queries. The single-attribute overload remains
 * available for custom services that do not use annotations.
 * If {@code pg_trgm}/{@code fuzzystrmatch} are not installed the typo stage fails with a database error, so enable
 * {@code typo-enabled} only after {@code CREATE EXTENSION}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FuzzySearchService {

	private final List<EntityManager> entityManagers;

	private record SearchField(String attribute, Set<String> bcs) {
	}

	private static final ClassValue<List<SearchField>> SEARCH_FIELDS = new ClassValue<>() {
		@Override
		protected List<SearchField> computeValue(Class<?> dto) {
			List<SearchField> fields = new ArrayList<>();
			ReflectionUtils.doWithFields(dto, field -> {
				FuzzySearch annotation = field.getDeclaredAnnotation(FuzzySearch.class);
				if (annotation != null) {
					String name = annotation.name().isBlank() ? field.getName() : annotation.name();
					fields.add(new SearchField(name, Set.copyOf(Arrays.asList(annotation.bc()))));
				}
			}, field -> !Modifier.isStatic(field.getModifiers()));
			return List.copyOf(fields);
		}
	};

	static List<String> attributes(Class<?> dto, String bc) {
		return SEARCH_FIELDS.get(dto).stream()
				.filter(field -> field.bcs().isEmpty() || field.bcs().contains(bc))
				.map(SearchField::attribute).distinct().toList();
	}

	public <E> Specification<E> applyToBc(BusinessComponent bc, Class<E> entity, Class<?> dto, Specification<E> scope) {
		if (!FuzzyTextSearch.isEnabled() || bc.getParameters() == null) {
			return scope;
		}
		String query = bc.getParameters().getParameter("query");
		if (query == null || query.isBlank()) {
			return scope;
		}
		List<String> names = attributes(dto, bc.getName());
		if (names.isEmpty()) {
			return scope;
		}
		var model = entityManager(entity).getMetamodel().entity(entity);
		List<SingularAttribute<? super E, String>> fields = names.stream()
				.<SingularAttribute<? super E, String>>map(name -> model.getSingularAttribute(name, String.class)).toList();
		return SpecificationUtils.and(scope, search(entity, fields, query, scope));
	}

	/**
	 * @param entityClass entity of the data source
	 * @param attribute text attribute to search in
	 * @param query text typed by the user (the request parameter {@code query})
	 * @param otherConditions the other conditions of the data source, used only to decide whether the exact stage
	 *         finds something; may be null
	 * @return the search predicate to be executed in the same transaction as this call
	 */
	public <E> Specification<E> contains(
			Class<E> entityClass,
			SingularAttribute<? super E, String> attribute,
			String query,
			Specification<E> otherConditions) {
		if (!FuzzyTextSearch.isEnabled()) {
			return (root, cq, cb) -> FuzzyTextSearch.contains(cb, root.get(attribute), query);
		}
		return search(entityClass, List.of(attribute), query, otherConditions);
	}

	private <E> Specification<E> search(Class<E> entityClass, List<SingularAttribute<? super E, String>> attributes,
			String query, Specification<E> otherConditions) {
		List<String> tokens = FuzzyTextSearch.tokens(query);
		if (tokens.isEmpty()) {
			return (root, cq, cb) -> cb.conjunction();
		}
		Specification<E> exact = (root, cq, cb) -> FuzzyTextSearch.matchFields(
				cb, attributes.stream().map(root::get).toList(), tokens, false);
		if (!FuzzyTextSearch.isTypoEnabled() || tokens.stream().noneMatch(FuzzyTextSearch::isFuzzyToken)) {
			return exact;
		}
		EntityManager entityManager = entityManager(entityClass);
		if (!isPostgreSql(entityManager)) {
			log.debug("typo search is PostgreSQL only, exact search is used");
			return exact;
		}
		int fallbackBelow = Math.max(1, FuzzyTextSearch.getSettings().getTypoFallbackBelow());
		if (countUpTo(entityManager, entityClass, withOther(exact, otherConditions), fallbackBelow) >= fallbackBelow) {
			return exact;
		}
		setSimilarityThreshold(entityManager);
		return (root, cq, cb) -> {
			List<Path<String>> fields = attributes.stream().map(root::get).toList();
			if (entityClass.equals(cq.getResultType())) {
				Order order = FuzzyTextSearch.typoOrderForFields(cb, fields, tokens);
				if (order != null) {
					cq.orderBy(order);
				}
			}
			return FuzzyTextSearch.matchFields(cb, fields, tokens, true);
		};
	}

	private static <E> Specification<E> withOther(Specification<E> exact, Specification<E> other) {
		return other == null ? exact : exact.and(other);
	}

	private <E> int countUpTo(EntityManager entityManager, Class<E> entityClass, Specification<E> spec, int limit) {
		CriteriaBuilder cb = entityManager.getCriteriaBuilder();
		CriteriaQuery<Integer> cq = cb.createQuery(Integer.class);
		Root<E> root = cq.from(entityClass);
		cq.select(cb.literal(1)).where(spec.toPredicate(root, cq, cb)).orderBy();
		return entityManager.createQuery(cq).setMaxResults(limit).getResultList().size();
	}

	/**
	 * {@code <%} compares with {@code pg_trgm.word_similarity_threshold}; {@code set_config(.., true)} is local to
	 * the current transaction, so it affects only this request.
	 */
	private void setSimilarityThreshold(EntityManager entityManager) {
		double threshold = Math.min(1.0, Math.max(0.0, FuzzyTextSearch.getSettings().getTypoThreshold()));
		entityManager.createNativeQuery("select set_config('pg_trgm.word_similarity_threshold', :value, true)")
				.setParameter("value", Double.toString(threshold))
				.getSingleResult();
	}

	private EntityManager entityManager(Class<?> entityClass) {
		return entityManagers.stream()
				.filter(em -> em.getMetamodel().getEntities().stream()
						.anyMatch(e -> Objects.equals(e.getJavaType(), entityClass)))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Can't find EntityManager for entity: " + entityClass));
	}

	private static boolean isPostgreSql(EntityManager entityManager) {
		var sessionFactory = entityManager.unwrap(Session.class).getSessionFactory();
		if (sessionFactory instanceof SessionFactoryImplementor implementor) {
			Dialect dialect = implementor.getJdbcServices().getDialect();
			return dialect instanceof PostgreSQLDialect;
		}
		return false;
	}

}
