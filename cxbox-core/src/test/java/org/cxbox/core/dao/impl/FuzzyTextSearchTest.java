package org.cxbox.core.dao.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FuzzyTextSearchTest {

	@Test
	void escapeLikeEscapesWildcards() {
		assertThat(FuzzyTextSearch.escapeLike("50%_a")).isEqualTo("50" + (char) 92 + "%" + (char) 92 + "_a");
	}

	@Test
	void defaultThreshold() {
		assertThat(FuzzyTextSearch.threshold()).isEqualTo(0.4);
	}

}
