/*
 * © OOO "SI IKS LAB", 2022-2026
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

package org.cxbox.meta.data;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import java.util.Locale;
import lombok.SneakyThrows;
import org.cxbox.api.util.i18n.LocalizationFormatter;
import org.cxbox.meta.ui.model.json.WidgetOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * Widget options are localized the same way as before they became a typed model: the object is serialized to a
 * string, {@code {{key}}} is replaced by the existing localization, the result goes to the response as raw JSON.
 */
class WidgetDtoOptionsSerializationTest {

	private static final String KEY = "action.save";

	// WidgetDTO is annotated with @JsonFilter("") that the application mapper configures
	private final ObjectMapper mapper = new ObjectMapper()
			.setFilterProvider(new SimpleFilterProvider().setFailOnUnknownId(false))
			.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

	@BeforeEach
	void setLocale() {
		LocaleContextHolder.setLocale(Locale.ENGLISH);
	}

	@AfterEach
	void resetLocale() {
		LocaleContextHolder.resetLocaleContext();
	}

	@Test
	void translationsAreAppliedInsideOptions() {
		final String translation = LocalizationFormatter.i18n("{{" + KEY + "}}");
		assertThat(translation).isNotEqualTo("{{" + KEY + "}}");

		var options = serializedOptions("{'title': '{{" + KEY + "}}', 'nested': {'items': ['{{" + KEY + "}}', 'plain']}}");

		assertThat(options.get("title").asText()).isEqualTo(translation);
		assertThat(options.get("nested").get("items").get(0).asText()).isEqualTo(translation);
		assertThat(options.get("nested").get("items").get(1).asText()).isEqualTo("plain");
	}

	@Test
	void structureAndTextWithoutKeysStayAsIs() {
		var source = "{'title': 'plain', 'custom': {'a': [1, true, null]}, 'text': 'a { b } c'}";

		assertThat(serializedOptions(source)).isEqualTo(tree(source));
	}

	@Test
	void unknownKeyIsHandledByExistingLocalization() {
		var source = "{'title': '{{no.such.key}}', 'custom': {'a': [1, true, null]}}".replace('\'', '"');

		// the existing formatter decides what an unknown key becomes (MessageSourceAccessor gives an empty string)
		assertThat(serializedOptions(source)).isEqualTo(tree(LocalizationFormatter.i18n(source)));
	}

	@Test
	void optionsAreWrittenAsObjectNotAsString() {
		var json = serializedOptions("{'a': 1}");

		assertThat(json.isObject()).isTrue();
	}

	@Test
	void sameOutputAsLocalizationOfTheSourceString() {
		var source = ("{'title': '{{" + KEY + "}}', 'stats': {'valueFieldKey': 'x'}}").replace('\'', '"');

		assertThat(serializedOptions(source)).isEqualTo(tree(LocalizationFormatter.i18n(source)));
	}

	@Test
	void deserializationRestoresOptions() throws Exception {
		var json = "{\"type\":\"Tree\",\"options\":{\"tree\":{\"parentFieldKey\":\"p\"},\"custom\":1}}";

		var widget = mapper.readValue(json, WidgetDTO.class);

		assertThat(widget.getOptions().getTree().getParentFieldKey()).isEqualTo("p");
		assertThat(widget.getOptions().get("custom")).isEqualTo(1);
	}

	@SneakyThrows
	private JsonNode serializedOptions(String singleQuotedJson) {
		var widget = new WidgetDTO().setOptions(WidgetOptions.of(tree(singleQuotedJson)));
		return mapper.readTree(mapper.writeValueAsString(widget)).get("options");
	}

	@SneakyThrows
	private JsonNode tree(String singleQuotedJson) {
		return mapper.readTree(singleQuotedJson.replace('\'', '"'));
	}

}
