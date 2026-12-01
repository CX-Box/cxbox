package org.cxbox.core.dao.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.cxbox.core.util.filter.FuzzySearch;
import org.cxbox.core.util.filter.SearchParameter;
import org.junit.jupiter.api.Test;

class FuzzyQuerySpecificationTest {

	static class BaseDto {

		@FuzzySearch
		String fullName;

	}

	static class Dto extends BaseDto {

		@FuzzySearch(name = "contact.lastName")
		String contact;

		@FuzzySearch
		@SearchParameter(name = "addr.line")
		String address;

		String ignored;

	}

	static class PlainDto {

		String name;

	}

	@Test
	void pathsFromAnnotationSearchParameterAndFieldName() {
		assertThat(FuzzyQuerySpecification.searchPaths(Dto.class))
				.containsExactlyInAnyOrder("fullName", "contact.lastName", "addr.line");
	}

	@Test
	void noMarkedFieldsMeansNoPaths() {
		assertThat(FuzzyQuerySpecification.searchPaths(PlainDto.class)).isEqualTo(List.of());
	}

	@Test
	void nothingIsAppliedWithoutParameters() {
		assertThat(FuzzyQuerySpecification.of(Dto.class, null)).isNull();
	}

}
