package org.cxbox.core.dao.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.cxbox.core.config.properties.SearchProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CXBOX-1456. Reference model of the search (the SQL side must give the same answers, see the description of the
 * ticket): which kinds of input are found by the exact stage, which only by the typo stage, which are not found.
 */
class FuzzyTextSearchTest {

	private static final String FULL_NAME = "Фёдоров Пётр Сергеевич";

	@BeforeEach
	void enable() {
		SearchProperties.Fuzzy settings = new SearchProperties.Fuzzy();
		settings.setEnabled(true);
		settings.setTypoEnabled(true);
		FuzzyTextSearch.configure(settings);
	}

	@AfterEach
	void reset() {
		FuzzyTextSearch.configure(new SearchProperties.Fuzzy());
	}

	@Test
	void escapeLikeEscapesWildcards() {
		assertThat(FuzzyTextSearch.escapeLike("50%_a")).isEqualTo("50" + (char) 92 + "%" + (char) 92 + "_a");
	}

	@Test
	void disabledByDefault() {
		FuzzyTextSearch.configure(new SearchProperties.Fuzzy());
		assertThat(FuzzyTextSearch.isEnabled()).isFalse();
		assertThat(FuzzyTextSearch.isTypoEnabled()).isFalse();
	}

	@Test
	void typoStageNeedsBothFlags() {
		SearchProperties.Fuzzy settings = new SearchProperties.Fuzzy();
		settings.setTypoEnabled(true);
		FuzzyTextSearch.configure(settings);
		assertThat(FuzzyTextSearch.isTypoEnabled()).isFalse();
	}

	@Test
	void tokensAreNormalizedAndLimited() {
		assertThat(FuzzyTextSearch.tokens("  ФЁДОРОВ,  «Пётр» - ПЁТР ")).containsExactly("федоров", "петр");
		assertThat(FuzzyTextSearch.tokens(null)).isEmpty();
		assertThat(FuzzyTextSearch.tokens("   ")).isEmpty();
		assertThat(FuzzyTextSearch.tokens("a b c d e f g h i j k l")).hasSize(10);
		assertThat(FuzzyTextSearch.tokens("x".repeat(100)).get(0)).hasSize(64);
	}

	@Test
	void turkishLocaleDoesNotBreakLowerCase() {
		java.util.Locale previous = java.util.Locale.getDefault();
		java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
		try {
			assertThat(FuzzyTextSearch.tokens("INDIA")).containsExactly("india");
		} finally {
			java.util.Locale.setDefault(previous);
		}
	}

	@Test
	void exactStageFindsWhatTheUserCanTypeCorrectly() {
		// case, ё/е, order of words, punctuation, quotes, extra spaces, part of a word, several words
		for (String query : List.of("фёдоров", "ФЕДОРОВ", "федоров", "петр федоров", "  федоров   петр ", "«Фёдоров»",
				"фёдоров, пётр", "дор", "ров пет", "сергеевич", "Фёдоров Пётр Сергеевич")) {
			assertThat(FuzzyTextSearch.exactMatches(FULL_NAME, query)).as(query).isTrue();
		}
	}

	@Test
	void exactStageDoesNotFindTypos() {
		for (String query : List.of("федров", "федаров", "федроов", "фёдоров петор", "ивонов")) {
			assertThat(FuzzyTextSearch.exactMatches(FULL_NAME, query)).as(query).isFalse();
		}
	}

	@Test
	void typoStageFindsOneAndTwoEditsOfLongWords() {
		// 6+ letters: 2 edits; the checked kinds of typos
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федров")).as("missing letter").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федоров")).as("exact is also typo-match").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федоррв")).as("wrong letter").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федороов")).as("extra letter").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "фдеоров")).as("swapped neighbours = 2 edits").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федаров")).as("wrong vowel").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федоров петор")).as("typo in 2nd word").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федров серг")).as("typo with an exact prefix").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "сергевич")).as("missing letter, other word").isTrue();
	}

	@Test
	void typoStageAllowsOneEditInShortWords() {
		assertThat(FuzzyTextSearch.typoMatches("Иван Петров", "ивна")).as("swap in 4 letters = 2 edits").isFalse();
		assertThat(FuzzyTextSearch.typoMatches("Иван Петров", "иван")).isTrue();
		assertThat(FuzzyTextSearch.typoMatches("Иван Петров", "ивн")).as("3 letters, 1 missing").isTrue();
		assertThat(FuzzyTextSearch.typoMatches("Иван Петров", "иваан")).as("1 extra in 5 letters").isTrue();
		assertThat(FuzzyTextSearch.typoMatches("Иван Петров", "ивон")).as("1 wrong in 4 letters").isTrue();
	}

	@Test
	void typoStageLimits() {
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федоровв петрр")).as("2 words, each 1 edit").isTrue();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федрв")).as("5 letters allow 1 edit, here 2").isFalse();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "кузнецов")).as("other word").isFalse();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "пр")).as("2 letters are only an exact substring").isFalse();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "пе")).as("2 letters, exact substring").isTrue();
		assertThat(FuzzyTextSearch.typoMatches("ООО Альфа 24", "24")).as("number, exact").isTrue();
		assertThat(FuzzyTextSearch.typoMatches("ООО Альфа 24", "25")).as("number, no typo tolerance").isFalse();
	}

	@Test
	void typoStageDoesNotFixKeyboardLayoutOrTransliteration() {
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "atljhjd")).as("wrong layout").isFalse();
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "fedorov")).as("transliteration").isFalse();
	}

	@Test
	void typoStageDoesNotFixMissingSpace() {
		assertThat(FuzzyTextSearch.typoMatches(FULL_NAME, "федоровпетр")).as("space missed").isFalse();
	}

	@Test
	void levenshtein() {
		assertThat(FuzzyTextSearch.levenshtein("федров", "федоров")).isEqualTo(1);
		assertThat(FuzzyTextSearch.levenshtein("федров", "федор")).isEqualTo(2);
		assertThat(FuzzyTextSearch.levenshtein("", "ab")).isEqualTo(2);
		String supplementaryLetter = new String(Character.toChars(0x10428));
		assertThat(FuzzyTextSearch.levenshtein("a" + supplementaryLetter + "b", "ab")).isEqualTo(1);
	}

	@Test
	void allowedDistanceDependsOnLength() {
		assertThat(FuzzyTextSearch.allowedDistance(3)).isEqualTo(1);
		assertThat(FuzzyTextSearch.allowedDistance(5)).isEqualTo(1);
		assertThat(FuzzyTextSearch.allowedDistance(6)).isEqualTo(2);
		assertThat(FuzzyTextSearch.allowedDistance(20)).isEqualTo(2);
	}

}
