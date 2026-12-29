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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.criteria.Predicate;
import java.util.List;
import org.cxbox.core.config.properties.SearchProperties;
import org.cxbox.core.crudma.bc.BusinessComponent;
import org.cxbox.core.crudma.bc.impl.BcDescription;
import org.cxbox.core.util.filter.FuzzySearch;
import org.cxbox.core.util.filter.SearchParameter;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

class BcFuzzySearchTest {

	@Entity(name = "FuzzyClient")
	static class Client {
		@Id
		Long id;
		String fullName;
		String address;
	}

	static class SharedDto {
		@FuzzySearch(bc = {"clients", "names"}, name = "fullName")
		@SearchParameter(name = "someOtherColumn")
		String label;

		@SearchParameter
		String phone;
	}

	static class ClientDto extends SharedDto {
		@FuzzySearch(bc = "clients")
		String address;
	}

	static class GlobalDto {
		@FuzzySearch
		String fullName;
	}

	private final SearchProperties.Fuzzy previous = FuzzyTextSearch.getSettings();
	private final SearchProperties.Fuzzy settings = new SearchProperties.Fuzzy();
	private final Specification<Client> scope = (root, cq, cb) -> cb.isNotNull(root.get("id"));

	@BeforeEach
	void enable() {
		settings.setEnabled(true);
		FuzzyTextSearch.configure(settings);
	}

	@AfterEach
	void restore() {
		FuzzyTextSearch.configure(previous);
	}

	private BusinessComponent bc(String name) {
		BcDescription description = mock(BcDescription.class);
		when(description.getName()).thenReturn(name);
		return new BusinessComponent(null, null, description);
	}

	@Test
	void inheritedFieldsAreScopedToTheDeclaredBcs() {
		assertThat(FuzzySearchService.attributes(ClientDto.class, "clients")).containsExactlyInAnyOrder("fullName", "address");
		assertThat(FuzzySearchService.attributes(ClientDto.class, "names")).containsExactly("fullName");
		assertThat(FuzzySearchService.attributes(ClientDto.class, "other")).isEmpty();
		assertThat(FuzzySearchService.attributes(GlobalDto.class, "other")).containsExactly("fullName");
	}

	@Test
	void columnFiltersAndBlankQueryDoNotTriggerSearch() {
		var service = new FuzzySearchService(List.of());
		var bc = bc("clients");
		bc.getParameters().setParameter("fullName.contains", "Ann");
		assertThat(service.applyToBc(bc, Client.class, ClientDto.class, scope)).isSameAs(scope);
		bc.getParameters().setParameter("query", "  ");
		assertThat(service.applyToBc(bc, Client.class, ClientDto.class, scope)).isSameAs(scope);
	}

	@Test
	void disabledOrUnannotatedBcPreservesOriginalSpecification() {
		var service = new FuzzySearchService(List.of());
		var bc = bc("other");
		bc.getParameters().setParameter("query", "Ann");
		assertThat(service.applyToBc(bc, Client.class, ClientDto.class, scope)).isSameAs(scope);
		settings.setEnabled(false);
		assertThat(service.applyToBc(bc, Client.class, GlobalDto.class, scope)).isSameAs(scope);
	}

	@Test
	void hibernateCombinesScopeAndTokensAcrossBothAttributes() {
		var registry = new StandardServiceRegistryBuilder()
				.applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
				.applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect").build();
		try (SessionFactory factory = new MetadataSources(registry).addAnnotatedClass(Client.class)
				.buildMetadata().buildSessionFactory(); var em = factory.createEntityManager()) {
			var service = new FuzzySearchService(List.of(em));
			var bc = bc("clients");
			bc.getParameters().setParameter("query", "Ann Moscow");
			var spec = service.applyToBc(bc, Client.class, ClientDto.class, scope);
			var cb = factory.getCriteriaBuilder();
			var cq = cb.createQuery(Client.class);
			var root = cq.from(Client.class);
			cq.where(spec.toPredicate(root, cq, cb));
			assertThat(cq.getRestriction().getOperator()).isEqualTo(Predicate.BooleanOperator.AND);
			assertThat(countAlternatives(cq.getRestriction())).isEqualTo(2);
			em.createQuery(cq);
		} finally {
			StandardServiceRegistryBuilder.destroy(registry);
		}
	}

	private int countAlternatives(Predicate predicate) {
		if (predicate.getOperator() == Predicate.BooleanOperator.OR) {
			assertThat(predicate.getExpressions()).hasSize(2);
			return 1;
		}
		return predicate.getExpressions().stream().filter(Predicate.class::isInstance)
				.map(Predicate.class::cast).mapToInt(this::countAlternatives).sum();
	}
}
