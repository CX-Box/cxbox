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
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.cxbox.core.config.properties.SearchProperties;
import org.hibernate.Session;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

/**
 * CXBOX-1456: builds the {@link Specification} of the fuzzy search for one text field. Use it from
 * {@code getSpecification(bc)} of the service of a {@code suggestionPickList} data source:
 * <pre>{@code
 * String query = bc.getParameters().getParameter("query");
 * Specification<Client> search = fuzzySearchService.contains(Client.class, Client_.fullName, query, specification);
 * return and(search, specification);
 * }</pre>
 * <ol>
 *   <li>{@code cxbox.search.fuzzy.enabled=false}: old behaviour, {@code lower(col) LIKE '%query%'};</li>
 *   <li>enabled: the exact stage ({@link FuzzyTextSearch#contains}), works on PostgreSQL and Oracle;</li>
 *   <li>{@code typo-enabled=true}, PostgreSQL, and the exact stage found fewer than {@code typo-fallback-below} rows
 *       (checked with one cheap {@code LIMIT 1} query): the typo stage ({@link FuzzyTextSearch#typoPredicate}),
 *       ordered by the edit distance.</li>
 * </ol>
 * If {@code pg_trgm}/{@code fuzzystrmatch} are not installed the typo stage fails with a database error, so enable
 * {@code typo-enabled} only after {@code CREATE EXTENSION}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FuzzySearchService {

	private final List<EntityManager> entityManagers;

	/**
	 * @param entityClass entity of the data source
	 * @param attribute text attribute to search in
	 * @param query text typed by the user (the request parameter {@code query})
	 * @param otherConditions the other conditions of the data source, used only to decide whether the exact stage
	 *         finds something; may be null
	 */
	public <E> Specification<E> contains(
			Class<E> entityClass,
			SingularAttribute<? super E, String> attribute,
			String query,
			Specification<E> otherConditions) {
		if (!FuzzyTextSearch.isEnabled()) {
			return (root, cq, cb) -> FuzzyTextSearch.contains(cb, root.get(attribute), query);
		}
		List<String> tokens = FuzzyTextSearch.tokens(query);
		if (tokens.isEmpty()) {
			return (root, cq, cb) -> cb.conjunction();
		}
		Specification<E> exact = (root, cq, cb) -> FuzzyTextSearch.exactPredicate(cb, root.get(attribute), tokens);
		if (!FuzzyTextSearch.isTypoEnabled()) {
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
			Path<?> field = root.get(attribute);
			if (!Long.class.equals(cq.getResultType())) {
				Order order = FuzzyTextSearch.typoOrder(cb, field, tokens);
				if (order != null) {
					cq.orderBy(order);
				}
			}
			return FuzzyTextSearch.typoPredicate(cb, field, tokens);
		};
	}

	private static <E> Specification<E> withOther(Specification<E> exact, Specification<E> other) {
		return other == null ? exact : exact.and(other);
	}

	private <E> long countUpTo(EntityManager entityManager, Class<E> entityClass, Specification<E> spec, int limit) {
		CriteriaBuilder cb = entityManager.getCriteriaBuilder();
		CriteriaQuery<Long> cq = cb.createQuery(Long.class);
		Root<E> root = cq.from(entityClass);
		cq.select(root.get("id")).where(spec.toPredicate(root, cq, cb));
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

	/**
	 * Properties of the current run, for logs/diagnostics.
	 */
	SearchProperties.Fuzzy settings() {
		return FuzzyTextSearch.getSettings();
	}

}
